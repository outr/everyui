package everyui.render

import android.content.{Context, Intent}
import android.content.pm.PackageManager
import android.os.{Bundle, Handler, Looper}
import everyui.SettingsPage
import everyui.activity.ServiceRuntime
import everyui.app.screen.ScreenManager
import everyui.async.Task
import everyui.background.{Background, BackgroundApp, RestartReason, WorkRequest}
import everyui.location.{Fixes, Geofences, Visits}
import everyui.push.{OngoingNotice, ReplyOutcome}
import java.util.concurrent.atomic.AtomicBoolean
import scala.jdk.CollectionConverters.*

/** What runs with the app closed (`everyui.background`) on Android: the app's `BackgroundApp`, loaded by the name its
  * manifest gives under the application's meta-data "everyui.background" (sbt-everyui writes it from
  * `everyuiBackground`, with `BackgroundReceiver`, `BackgroundStart` and WorkManager's components), and made ready
  * once a process; the handlers it is asked to run, each held to a deadline; scheduled work (`BackgroundWork`, on
  * WorkManager), ongoing notices (`OngoingNotices`) and the settings pages (`SettingsPages`).
  *
  * A receiver or a job runs with no activity, often in a process started for it alone, so nothing here needs one:
  * the application's context, its settings and its secrets, and the network made ready where no activity has. Each
  * handler is started on the main thread, as the app's own tasks are. */
object BackgroundAccess {
  /** An ongoing notice's action that runs in the background, as `BackgroundReceiver` hears it. */
  val noticeIntent = "everyui.background.NOTICE"
  /** An ongoing notice swiped away, or a plain one that tells of it (`Notice.tellsDismissal`). */
  val dismissedIntent = "everyui.background.DISMISSED"
  /** A notification of a set taken away for a newer one (`NoticeSets`), its set's name with it (`setExtra`). */
  val foldedIntent = "everyui.background.FOLDED"
  val setExtra = "everyui.background.set"
  /** On a plain notice's dismissal: when its time runs out (the clock since the device started, milliseconds; 0 for
    * none), as Android tells of that the same way. */
  val deadlineExtra = "everyui.background.deadline"
  val noticeExtra = "everyui.background.notice"
  val actionExtra = "everyui.background.action"
  val argsExtra = "everyui.background.args"
  /** An open tap's extra, which the activity's new intent is told by (`tapped`). */
  val openedExtra = "everyui.background.opened"
  /** A notice's button tapped: the notification's tag, taken away as the tap is heard (`Notices`). */
  val cancelExtra = "everyui.background.cancel"
  /** On a notice's reply: what its notification is shown as, its tag and id, and whether it stays once answered. */
  val replyTagExtra = "everyui.background.reply.tag"
  val replyIdExtra = "everyui.background.reply.id"
  val staysExtra = "everyui.background.stays"
  /** Whom a notice's action is for (`Push.onlyFor`'s mark as it was posted), none where it is for anyone. */
  val forExtra = "everyui.background.for"
  /** A notice's button that opened the app to be unlocked, its action to run there (`NoticeAction.opensToUnlock`). */
  val unlockedExtra = "everyui.background.unlocked"
  private val appMeta = "everyui.background"

  /** How long a receiver's handler (a restart, a notice's action) has before the receiver lets go: Android's limit
    * for a broadcast in the background is a minute, and a short one keeps the process from being taken as hung. */
  val receiverDeadline: Long = 10000L
  /** How long a position due (`LocationAccess.wakeIntent`) has: 20 seconds to be fixed, and the app's own handler after
    * it, within the minute Android gives a broadcast in the background, which an alarm's is. */
  val fixDeadline: Long = 30000L
  /** How long work has before it is taken as needing another try: WorkManager stops a run at ten minutes. */
  val jobDeadline: Long = 570000L

  private lazy val main = new Handler(Looper.getMainLooper)
  @volatile private var ready = false

  /** The app's `BackgroundApp` made ready in this process, once: the runtime, the network where no activity has made
    * it ready, and the app's object, loaded by name and prepared. */
  def start(context: Context): Unit = synchronized {
    ServiceRuntime.init(context)
    if (!ready) {
      ready = true
      if (Host.activity == null) everyui.network.NetworkBackend.init()
      app(context).foreach { a =>
        try Background.start(a)
        catch { case t: Throwable => Platform.logError("background: the app's BackgroundApp failed to prepare", t) }
      }
    }
  }

  private def named(context: Context): Option[String] = try {
    val info = context.getPackageManager.getApplicationInfo(context.getPackageName, PackageManager.GET_META_DATA)
    Option(info.metaData).flatMap(m => Option(m.getString(appMeta))).filter(_.nonEmpty)
  }
  catch { case _: Throwable => None }

  private def app(context: Context): Option[BackgroundApp] = named(context) match {
    case Some(name) =>
      try {
        // a Scala object: its class, and the one instance it holds
        val module = Class.forName(name + "$", true, context.getClassLoader).getField("MODULE$")
        Some(module.get(null).asInstanceOf[BackgroundApp])
      }
      catch {
        case t: Throwable =>
          Platform.logError("background: the app's BackgroundApp " + name + " could not be loaded", t)
          None
      }
    case None =>
      Platform.log("background: the manifest names no BackgroundApp (meta-data " + appMeta + ")")
      None
  }

  @volatile private var declared: Option[Boolean] = None

  /** Whether the app's manifest names a `BackgroundApp`, so its receiver and job service are there. */
  /** The app registered its BackgroundApp (`Background.register`): nothing waits for it here. */
  def registered(): Unit = ()

  def supported(): Boolean = declared.getOrElse {
    val is = try named(ServiceRuntime.context).nonEmpty catch { case _: IllegalStateException => false }
    declared = Some(is)
    is
  }

  // how many of the app's handlers are running, its scheduled work, a push's, a notice's button or reply among them
  private val working = new java.util.concurrent.atomic.AtomicInteger

  /** Whether any of the app's handlers is running with the app closed or open: an update of the app itself waits for it
    * (`SelfUpdateAccess`), as Android would end it half done. */
  private[render] def atWork: Boolean = working.get > 0

  /** `task` started on the main thread, and `done` with its answer, or with `otherwise` once `deadline` passes or
    * where it fails; once either way. `ownUpdate`: it is of the app's update of itself, which waits for no such
    * (`atWork`). */
  def run[T](what: String, task: => Task[T], deadline: Long, otherwise: T, ownUpdate: Boolean = false)
            (done: T => Unit): Unit = {
    val once = new AtomicBoolean(false)
    if (!ownUpdate) working.incrementAndGet()
    val answer = (t: T) => if (once.compareAndSet(false, true)) {
      if (!ownUpdate) working.decrementAndGet()
      try done(t) catch { case e: Throwable => Platform.logError("background: " + what + " answered", e) }
    }
    main.postDelayed(() => if (!once.get) {
      Platform.log("background: " + what + " had no answer in " + (deadline / 1000L).toString + " s")
      answer(otherwise)
    }, deadline)
    main.post(() =>
      try task.map(t => answer(t)).start()
      catch {
        case e: Throwable =>
          Platform.logError("background: " + what + " failed", e)
          answer(otherwise)
      })
  }

  /** What `BackgroundReceiver` heard: the device started, the app updated, a notice's action or its dismissal, a
    * position the passive provider passed on for the visits, or one of theirs due.
    * `finish` once the handler has answered or its deadline has passed. */
  def received(context: Context, intent: Intent, finish: () => Unit): Unit = {
    start(context)
    cancelled(context, intent)
    if (!forWhoIsHere(intent)) {
      left(context, intent)
      finish()
    }
    else if (intent != null && intent.hasExtra(replyTagExtra)) replied(context, intent, finish)
    else heard(context, intent, finish)
  }

  // whether a notice's action is for who is signed in here (`forExtra`)
  private def forWhoIsHere(intent: Intent): Boolean =
    intent == null || PushAccess.wanted(Option(intent.getStringExtra(forExtra)).getOrElse(""))

  // a notice's action of someone no longer signed in here: nothing of the app's run, and the notice, were it still
  // there, taken away
  private def left(context: Context, intent: Intent): Unit = {
    Platform.log("background: a notice's action for someone not signed in here dropped")
    val id = intent.getIntExtra(replyIdExtra, 0)
    Option(intent.getStringExtra(replyTagExtra))
      .orElse(Option(intent.getStringExtra(noticeExtra)).filter(_.nonEmpty).map(Notices.tagOf)).foreach { tag =>
        context.getSystemService(classOf[android.app.NotificationManager]).cancel(tag, id)
        NoticeSets.left(tag, id)
        NoticeGroups.settle(context)
      }
  }

  // the app's own action that a notice's press runs, and its args
  private def asked(intent: Intent): (String, Map[String, String]) =
    (Option(intent.getStringExtra(actionExtra)).getOrElse(""),
      Option(intent.getBundleExtra(argsExtra)).map(b =>
        b.keySet.asScala.toList.flatMap(k => Option(b.getString(k)).map(k -> _)).toMap)
        .getOrElse(Map.empty[String, String]))

  /** Words typed into a notice's button (`NoticeAction.input`): the `BackgroundApp`'s, app open or closed. Where it
    * shows nothing by then, the notice is taken away once it has answered, or put back as it was where the button
    * leaves it standing or no answer came (`NoticeReply.settle`), so Android's spinner always ends. */
  private def replied(context: Context, intent: Intent, finish: () => Unit): Unit = {
    val notice = Option(intent.getStringExtra(noticeExtra)).getOrElse("")
    val at = (Option(intent.getStringExtra(replyTagExtra)).getOrElse(""), intent.getIntExtra(replyIdExtra, 0))
    val stays = intent.getBooleanExtra(staysExtra, false)
    val (name, args) = asked(intent)
    val words = NoticeReply.words(intent).getOrElse("")
    val what = "notice " + notice + " reply " + name
    Platform.log("background: " + what)
    // not one its set takes away while the reply is on its way
    val n = NoticeSets.reply(at)
    val ended = Notices.handling(notice)
    run(what, Background.noticeReply(notice, name, args, words).map(_ => true), receiverDeadline, false) { answered =>
      ended()
      NoticeReply.settle(context, n, at, words, goes = answered && !stays)
      finish()
    }
  }

  private def heard(context: Context, intent: Intent, finish: () => Unit): Unit = {
    val action = Option(intent).flatMap(i => Option(i.getAction)).getOrElse("")
    val notice = Option(intent).flatMap(i => Option(i.getStringExtra(noticeExtra))).getOrElse("")
    val reply = Option.when(action == PushAccess.actionIntent)(PushAccess.actionOf(intent)).filter(_.text.nonEmpty)
    val handled: Option[(String, () => Task[Unit])] = action match {
      case _ if reply.nonEmpty => None
      case Intent.ACTION_BOOT_COMPLETED =>
        Some("restart (booted)" -> (() => restarted(RestartReason.Booted)))
      case Intent.ACTION_MY_PACKAGE_REPLACED =>
        Some("restart (updated)" -> (() => restarted(RestartReason.Updated)))
      case LocationAccess.passiveIntent =>
        Some("location (passive)" -> (() => Fixes.heard(LocationAccess.passiveFixes(intent))))
      case LocationAccess.wakeIntent =>
        Some("location (due)" -> (() => Fixes.woke()))
      case `noticeIntent` =>
        val (name, args) = asked(intent)
        // the notice's own press perhaps, which takes it away: the last of its group, its head with it
        NoticeGroups.settleSoon(context)
        Some(("notice " + notice + " action " + name) -> (() => Background.noticeAction(notice, name, args)))
      case PushAccess.actionIntent =>
        val chosen = PushAccess.actionOf(intent)
        // (a copy button copied as it was heard, and is taken away only where it says so)
        if (chosen.button.forall(_.copyText.isEmpty)) PushAccess.dismiss(context, intent)
        // the app's screens running hear it (Push.acted); otherwise its BackgroundApp does, with the app closed
        if (ScreenManager.running.nonEmpty) {
          main.post(() => everyui.push.Push.chose(chosen, go = false))
          Some(("push action " + chosen.id + " (the app hears it)") -> (() => Task.unit))
        }
        else Some(("push action " + chosen.id) -> (() => Background.pushAction(chosen)))
      case `dismissedIntent` =>
        // a plain notice's (`Notices`), whose time may have run out rather than the person swiped it away
        if (intent.hasExtra(deadlineExtra)) {
          NoticeSets.left(Notices.tagOf(notice), 0)
          NoticeGroups.settle(context)
        }
        if (NoticeSetRules.swiped(intent.getLongExtra(deadlineExtra, 0L), android.os.SystemClock.elapsedRealtime()))
          Some(("notice " + notice + " dismissed") -> (() => Background.noticeDismissed(notice)))
        else {
          Platform.log("background: notice " + notice + " timed out")
          None
        }
      case `foldedIntent` =>
        val set = Option(intent.getStringExtra(setExtra)).getOrElse("")
        Some(("notice " + notice + " of " + set + " folded") -> (() => Background.noticeFolded(notice, set)))
      case other =>
        Platform.log("background: nothing to do for " + other)
        None
    }
    (reply, handled) match {
      // a reply: the BackgroundApp's alone, app open or closed, and the notification posted again or taken away as it
      // answers, or shown with the reply once its deadline has passed
      case (Some(chosen), _) =>
        val what = "push reply " + chosen.id
        Platform.log("background: " + what)
        // not one its set takes away while the reply is on its way
        val at = PushAccess.shownAt(intent)
        val n = NoticeSets.reply(at)
        val since = PushAccess.gate.now
        run(what, Background.pushReply(chosen), receiverDeadline, ReplyOutcome.ReplyShown) { outcome =>
          NoticeSets.replied(n)
          PushAccess.replied(context, intent, chosen, outcome, since)
          finish()
        }
      case (None, Some((what, handler))) =>
        Platform.log("background: " + what)
        val ended = if (action == noticeIntent) Notices.handling(notice) else () => ()
        run(what, handler(), if (action == LocationAccess.wakeIntent) fixDeadline else receiverDeadline, ()) { _ =>
          ended()
          finish()
        }
      case (None, None) => finish()
    }
  }

  /** The device started or the app updated: the visits and the places put back (what Android forgot of them), an
    * update of the app's own doing told (`BackgroundApp.onUpdate`), then the app's `onRestart`. */
  private def restarted(reason: RestartReason): Task[Unit] = {
    try Visits.resume()
    catch { case t: Throwable => Platform.logError("background: visits not started again", t) }
    try Geofences.resume()
    catch { case t: Throwable => Platform.logError("background: places not watched again", t) }
    if (reason == RestartReason.Updated) SelfUpdateAccess.replaced().flatMap(_ => Background.restart(reason))
    else Background.restart(reason)
  }

  /** `args` as an intent's bundle of strings. */
  def bundle(args: Map[String, String]): Bundle = {
    val b = new Bundle
    args.foreach((k, v) => b.putString(k, v))
    b
  }

  /** The activity's new intent: an ongoing notice's open tap while the app runs, to its path (a launch has it as
    * `Host.path`). Where the app's screens are not running yet, the path is where they start. */
  def tapped(intent: Intent): Unit =
    if (intent != null && intent.getBooleanExtra(openedExtra, false)) {
      cancelled(Host.activity, intent)
      Option(intent.getStringExtra("path")).filter(_.nonEmpty).foreach { p =>
        if (ScreenManager.running.nonEmpty) ScreenManager.navigate(p)
        else Host.path = p
      }
      unlocked(Host.activity, intent)
    }

  /** The app opened by a notice's button that had to be unlocked first (before Android 12: `unlockedExtra`): its action
    * run, the app open. Called for a launch once the app's `main` has run, and for one already running (`tapped`). */
  def unlocked(context: Context, intent: Intent): Unit =
    if (context != null && intent != null && intent.getBooleanExtra(unlockedExtra, false)) {
      start(context)
      if (!forWhoIsHere(intent)) left(context, intent)
      else {
        val notice = Option(intent.getStringExtra(noticeExtra)).getOrElse("")
        val (name, args) = asked(intent)
        val what = "notice " + notice + " action " + name + " (unlocked)"
        Platform.log("background: " + what)
        val ended = Notices.handling(notice)
        run(what, Background.noticeAction(notice, name, args), receiverDeadline, ())(_ => ended())
      }
    }

  // a notice whose button was tapped taken away (`cancelExtra`: its tag)
  private[everyui] def cancelled(context: Context, intent: Intent): Unit =
    Option(intent).flatMap(i => Option(i.getStringExtra(cancelExtra))).foreach { tag =>
      try {
        context.getSystemService(classOf[android.app.NotificationManager]).cancel(tag, 0)
        NoticeSets.left(tag, 0)
        NoticeGroups.settle(context)
      }
      catch { case t: Throwable => Platform.logError("notice " + tag + " not taken away", t) }
    }

  // --- the shared objects' calls ---------------------------------------------------------------------------------

  def schedule(request: WorkRequest): Boolean = BackgroundWork.schedule(request)

  def cancel(key: String): Unit = BackgroundWork.cancel(key)

  def pending(key: String): Boolean = BackgroundWork.pending(key)

  def ongoingSupported(): Boolean = OngoingNotices.supported()

  def showOngoing(notice: OngoingNotice): Boolean = OngoingNotices.show(notice)

  def clearOngoing(key: String): Unit = OngoingNotices.clear(key)

  def openSettings(page: SettingsPage, done: Boolean => Unit): Unit = SettingsPages.open(page, done)

  def unusedAppRestrictions(done: Boolean => Unit): Unit = SettingsPages.unusedAppRestrictions(done)
}
