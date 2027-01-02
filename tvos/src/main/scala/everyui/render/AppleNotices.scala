package everyui.render

import everyui.Permission
import everyui.app.screen.ScreenManager
import everyui.async.Task
import everyui.background.Background
import everyui.i18n.Words
import everyui.push.{AppleNotice, Notice, NoticeTap, PushMessage}
import everyui.tvos.{uiNoticeAsk, uiNoticeDone, uiNoticeFront, uiNoticeListen, uiNoticePermission, uiNoticeShow}
import reactify.*

/** Notifications the app shows itself on an iPhone or an iPad (`Platform.showNotice`), and what is done of every one of
  * the app's, a push's handed on to `PushAccess` where the app uses pushes (`pushed`). Shown through iOS's notification
  * centre (swift/runtime/NoticeRuntime.swift) as `AppleNotice` says. An Apple TV shows none to read or press: there the
  * permission is refused and nothing is shown.
  *
  * iOS starts the app in the background for a button that does not open it, its `main` and its screens with it, and
  * waits for the app to say it is done: what runs is the app's `BackgroundApp`, which `main` registers
  * (`Background.register`), and it has 25 seconds. A press with the app closed goes to where the notice's `tap` says,
  * as the process that would run its `onClick` may have ended. */
private[render] object AppleNotices {
  /** The mark of who is signed in here (`Push.onlyFor`), "" where none is kept. */
  val markKept: String = "everyui.push.onlyFor"

  def mark: String = Platform.setting(markKept)

  /** What is done of a push, or of one shown as a push is: `(kind, ticket, action, text, said)`, `PushAccess`'s once the
    * app uses pushes. */
  var pushed: Option[(String, Int, String, String, Map[String, String]) => Unit] = None

  // --- the permission ------------------------------------------------------------------------------------------------

  lazy val permission: Var[Permission] = {
    val state = Var[Permission](Permission.Refused)
    if (!Platform.tv()) {
      read(p => state @= p)
      // the person may have changed it in Settings
      everyui.app.AppFront.onResume(() => read(p => state @= p))
    }
    state
  }

  /** The permission as iOS has it now. */
  def read(done: Permission => Unit): Unit = uiNoticePermission(state => done(
    if (state == 0) Permission.NotAsked else if (state == 2) Permission.Granted else Permission.Refused))

  /** The system's prompt, and whether notifications are allowed after it. */
  def ask(done: Boolean => Unit): Unit =
    if (Platform.tv()) done(false)
    else uiNoticeAsk { granted =>
      read(p => permission @= p)
      done(granted)
    }

  // --- showing one ---------------------------------------------------------------------------------------------------

  private var clicks: List[(String, () => Unit)] = Nil
  private var shown = 0
  // before the number of each: another process's notices may stand still, numbered from 1 too
  private val process = System.currentTimeMillis().toString

  def show(notice: Notice, onClick: () => Unit): Unit =
    if (!Platform.tv() && !(notice.onlyWhenHidden && uiNoticeFront())) {
      listen()
      shown += 1
      val click = process + "." + shown.toString
      // the latest of a tag has the click that counts, and the oldest go once there are many
      if (notice.tap.isEmpty) clicks = ((click, onClick) :: clicks).take(100)
      uiNoticeShow(AppleNotice.flat(AppleNotice.look(notice, Words("push.newNotification"))),
        AppleNotice.flat(AppleNotice.kept(notice, click, mark)), () => ())
    }

  // --- what is done of one -------------------------------------------------------------------------------------------

  private var listening = false

  /** All that is done of the app's notifications heard, from the first time the app uses any of them, or registers its
    * `BackgroundApp`: what came before that waits for it. */
  def listen(): Unit = if (!listening && !Platform.tv()) {
    listening = true
    uiNoticeListen((kind, ticket, action, text, said) => heard(kind, ticket, action, text, AppleNotice.pairs(said)))
  }

  private def heard(kind: String, ticket: Int, action: String, text: String, said: Map[String, String]): Unit =
    if (said.getOrElse(AppleNotice.ownKey, "") == "notice") own(kind, ticket, action, text, said)
    else pushed match {
      case Some(f) => f(kind, ticket, action, text, said)
      case None => uiNoticeDone(ticket, false)
    }

  private def own(kind: String, ticket: Int, action: String, text: String, said: Map[String, String]): Unit = {
    val tag = said.getOrElse("tag", "")
    if (kind == "press") AppleNotice.tap(said) match {
      case Some(tap) => run(tap, tag, "", ticket, again = false)
      case None =>
        val click = said.getOrElse(AppleNotice.clickKey, "")
        // (none in a process started since: the press has brought the app to the front, which is all there is to do)
        clicks.find(c => c._1 == click).foreach { c =>
          clicks = clicks.filterNot(o => o._1 == click)
          val f = c._2
          f()
        }
        uiNoticeDone(ticket, false)
    }
    else if (kind == "dismiss") ready(() => held(ticket, "notice " + tag + " dismissed", Background.noticeDismissed(tag)))
    else if (kind == "act") AppleNotice.tap(said, action) match {
      case Some(tap) => run(tap, tag, text, ticket, AppleNotice.stays(said, action))
      case None => uiNoticeDone(ticket, false)
    }
    else uiNoticeDone(ticket, false)
  }

  private def run(tap: NoticeTap, tag: String, text: String, ticket: Int, again: Boolean): Unit = tap match {
    case NoticeTap.OpenApp(path) =>
      Platform.openAt(path)
      uiNoticeDone(ticket, again)
    case NoticeTap.RunAction(name, args) => ready { () =>
      Platform.log("background: notice " + tag + " action " + name)
      held(ticket, "notice " + tag + " action " + name,
        if (text.nonEmpty) Background.noticeReply(tag, name, args, text) else Background.noticeAction(tag, name, args), again)
    }
  }

  /** `task`, the app's own handler, run, and iOS told once it has answered (or failed): until then the app is held, 25
    * seconds at most. */
  def held(ticket: Int, what: String, task: => Task[Unit], again: Boolean = false): Unit =
    begun(ticket, what, task.map(_ => uiNoticeDone(ticket, again)), again)

  /** `task` run, which says itself that `ticket` is done: said for it only where it fails as it starts. */
  def begun(ticket: Int, what: String, task: => Task[Unit], again: Boolean = false): Unit =
    try task.start()
    catch {
      case t: Throwable =>
        Platform.logError("background: " + what + " failed", t)
        uiNoticeDone(ticket, again)
    }

  // --- the app's BackgroundApp ---------------------------------------------------------------------------------------

  private var waiting: List[() => Unit] = Nil

  /** `f` once the app has registered its `BackgroundApp`, or its screens run without one: an app that iOS has just
    * started may read something before it does. One that does neither in five seconds is not waited for. */
  def ready(f: () => Unit): Unit =
    if (Background.app.nonEmpty || ScreenManager.running.nonEmpty) f()
    else {
      waiting = waiting :+ f
      Platform.after(5.0, () => registered())
    }

  /** The app registered its `BackgroundApp`: what waited for it runs. */
  def registered(): Unit = {
    listen()
    val all = waiting
    waiting = Nil
    all.foreach(f => f())
  }

  /** Whether one that names `mark` is for who is signed in here now. */
  def wanted(named: String): Boolean = PushMessage.isFor(named, mark)
}
