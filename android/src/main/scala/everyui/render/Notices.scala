package everyui.render

import android.app.{ActivityManager, Notification, NotificationManager, PendingIntent}
import android.content.{Context, Intent}
import android.os.{Build, SystemClock}
import everyui.Permission
import everyui.activity.ServiceRuntime
import everyui.background.Background
import everyui.push.{ConversationLine, LargeIcon, Notice, NoticeImportance, NoticeTime, PushConversation}
import reactify.*

import scala.collection.mutable

/** Notifications the app shows itself (`Platform.showNotice`), on the channel push notifications use ("everyui.push",
  * "Notifications"), so the person has one switch for both. A tag is the notification's tag, so a later one with the
  * same tag replaces it. A tap brings the app to the front with the notice's key, and the activity's new intent runs
  * what the tap does ([[tapped]]); one tapped after the app was closed only opens it. Not on a television, which shows
  * no notifications of this kind; Android 13 and later ask the person first (POST_NOTIFICATIONS in the manifest). A notice
  * of a conversation (`Notice.conversation`) is posted as the conversation's, stacked with its recent messages
  * (`ConversationNotices`).
  *
  * Its importance is its channel's: Default on that channel, Min, Low and High (Urgent with it, the highest a channel
  * is made at) each on one of their own beside it ("everyui.push.min", "everyui.push.low", "everyui.push.high"), which
  * the person can quieten or turn off apart; before Android 8 the notification's priority, Urgent the highest. Its
  * actions are buttons (`Notice.shownActions`, `NoticeButtons`): one that opens the app is its launch with the path, as
  * an ongoing notice's is (`OngoingNotices.pending`), one that runs an action a broadcast to `BackgroundReceiver`, which
  * runs the app's `BackgroundApp.onNoticeAction` with the notice's tag, open or closed, or `onNoticeReply` with the words
  * typed; each takes the notice away unless it says it stays (`NoticeAction.stays`).
  *
  * It needs no activity: a `BackgroundApp`'s handler (`onPush`) shows one from the application's context with the app
  * closed, whose press is its `tap` (`Notice.tap`), as the process that would run its `onClick` may have ended. Its own
  * look (`NoticeViews`), its channel (`PushAccess.open`), what a locked screen shows (`NoticeCover`), what stands
  * already (`NoticeSets`), its group (`NoticeGroups`), its time and its swipe are the notice's to ask for, each as it
  * was where it does not. */
object Notices {
  private val channel = "everyui.push"

  /** The channel a notice of `importance` is posted on, its name's word, and its importance. */
  private[render] def channelOf(importance: NoticeImportance): (String, String, NoticeImportance) = importance match {
    case NoticeImportance.Default => (channel, "system.notifications", NoticeImportance.Default)
    case NoticeImportance.Min => (channel + ".min", "system.notificationsSilent", NoticeImportance.Min)
    case NoticeImportance.Low => (channel + ".low", "system.notificationsQuiet", NoticeImportance.Low)
    case NoticeImportance.High | NoticeImportance.Urgent =>
      (channel + ".high", "system.notificationsUrgent", NoticeImportance.High)
  }
  private val notifications = "android.permission.POST_NOTIFICATIONS"

  def supported(): Boolean = if (Host.activity != null) !Platform.remoteNavigation() else OngoingNotices.supported()

  // the application's where there is no activity (OngoingNotices.supported says there is one of the two)
  private def context: Context = if (Host.activity != null) Host.activity else ServiceRuntime.context

  /** The tag Android knows a notice of `tag` by, a push's apart. */
  private[render] def tagOf(tag: String): String = "tag:" + tag

  /** Read again whenever the app comes back to the front, from the settings or anywhere else. */
  lazy val permission: Var[Permission] = {
    val state = Var[Permission](read())
    Platform.onResume(() => state @= read())
    state
  }

  private def manager: NotificationManager = context.getSystemService(classOf[NotificationManager])

  private def read(): Permission =
    if (!supported()) Permission.Refused
    else if (Build.VERSION.SDK_INT >= 33 && !Permissions.held(notifications)) Permissions.state(notifications)
    else if (NoticeChannels.enabled(manager)) Permission.Granted
    else Permission.Refused

  def ask(): Unit =
    if (supported() && Build.VERSION.SDK_INT >= 33) Permissions.ask(notifications)(_ => permission @= read())
    else permission @= read()

  private val handlers = new NoticeHandlers

  /** A button, a press or a reply of the notice `tag` heard, its handler about to run: what ends it, once it has
    * answered or run out of time. Until then nothing is posted by that tag where who it began for has signed out
    * (`Push.signedOut`, or another's mark kept). */
  private[render] def handling(tag: String): () => Unit = {
    val departures = PushAccess.gate.departures
    val mark = PushAccess.kept
    val n = handlers.begin(tag, () => PushAccess.gate.departures == departures && PushAccess.wanted(mark))
    () => handlers.end(n)
  }

  private val taps = mutable.LinkedHashMap.empty[String, () => Unit]
  private var shown = 0
  // before the number of a notice with no tag: another process's, whose notices may stand still, counted from 1 too
  private val process = java.lang.Long.toString(System.currentTimeMillis(), 36)

  // the key a notice is shown under, and what a press on it does in this process kept by it
  private def keyed(notice: Notice, onClick: () => Unit): String = synchronized {
    shown += 1
    val key = if (notice.tag.nonEmpty) tagOf(notice.tag) else "n" + process + "." + shown
    taps.remove(key)
    if (notice.tap.isEmpty) taps(key) = onClick
    while (taps.size > 100) taps.remove(taps.head._1)
    key
  }

  def show(notice: Notice, onClick: () => Unit): Unit =
    if (supported() && read() == Permission.Granted && !(notice.onlyWhenHidden && inFront())) {
      val context = this.context
      val notify = manager
      // an update alone, of one the person swiped away or that never was: nothing
      if (!notice.onlyIfShowing || (notice.tag.nonEmpty && NoticeSets.showing(notify, tagOf(notice.tag), 0)))
        post(context, notify, notice, keyed(notice, onClick))
      else Platform.log("notice: " + notice.tag + " is not shown, and this is an update alone: not posted")
    }

  private def post(context: Context, notify: NotificationManager, notice: Notice, key: String): Unit = {
    // the app's own channel, as a push's, or its importance's
    val (on, importance) = notice.channel match {
      case Some(c) =>
        PushAccess.open(notify, c)
        (c.id, c.importance)
      case None =>
        val (id, named, level) = channelOf(notice.importance)
        NoticeChannels.ensure(notify, id, PushCopy.word(named), NoticeChannels.level(level))
        (id, notice.importance)
    }
    val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
      .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
      .putExtra("everyui.notice", key)
    LaunchSeal.seal(context, launch)
    // whom its actions are for: heard after another has signed in here, they run nothing (BackgroundAccess)
    val mark = PushAccess.kept
    val pressed = notice.tap match {
      case Some(t) =>
        val said = NoticeButtonRules.said(t, mark)
        OngoingNotices.pending(context, notice.tag, t, OngoingNotices.code(key, 0, said), None,
          NoticeButtonRules.identifier(key, 0, said), mark)
      case None => PendingIntent.getActivity(context, key.hashCode, launch,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
    }
    val builder = NoticeChannels.builder(context, on, importance)
      .setSmallIcon(NoticeIcon.small(context, notice.noticeIcon))
      .setContentTitle(notice.title)
      .setContentText(notice.body)
      .setStyle(new Notification.BigTextStyle().bigText(notice.body))
      .setAutoCancel(true)
      .setContentIntent(pressed)
    notice.noticeColor.foreach(c => builder.setColor(NoticeIcon.argb(c)))
    if (notice.onlyIfShowing || notice.alertOnce) builder.setOnlyAlertOnce(true)
    NoticeCover(context, builder, notice.visibility, on, importance, notice.noticeIcon, notice.noticeColor)
    // taken away by Android itself after its time, its swipe told where the app asks, and counted in its set
    val time = notice.timeoutAfter.flatMap(NoticeTime.millis)
    if (Build.VERSION.SDK_INT >= 26) time.foreach(t => builder.setTimeoutAfter(t))
    if (notice.tellsDismissal && notice.tag.nonEmpty && Background.supported)
      builder.setDeleteIntent(OngoingNotices.dismissed(context, notice.tag, OngoingNotices.code(key, -1),
        // (before Android 8 none runs out, so there every going is the person's)
        if (Build.VERSION.SDK_INT >= 26) time.map(t => SystemClock.elapsedRealtime() + t).getOrElse(0L) else 0L))
    NoticeSets.mark(builder, notice.set, notice.tag)
    val conversation = notice.conversation.filter(_ => ConversationNotices.supported)
    // its own look, whose pictures are its own
    val drawn = conversation.isEmpty && NoticeViews.set(context, builder, notice, key, mark)
    // the group it names, or for a conversation's and one with its own look a group of its own (Android folds those
    // with none together). Each group has a head (NoticeGroups), which goes with the last of it: the delete intent
    // says so, that of `tellsDismissal` where the app asked for one
    val group = notice.group.filter(_.nonEmpty).orElse(conversation.map(c => PushConversation.shortcutId(c.id)))
      .getOrElse(if (drawn) "everyui.notice:" + key else "")
    if (group.nonEmpty) {
      builder.setGroup(group)
      if (!notice.tellsDismissal || notice.tag.isEmpty || !Background.supported)
        NoticeGroups.leaving(context, key, 0).foreach(i => builder.setDeleteIntent(i))
    }
    // its buttons: the app opened at a path, its BackgroundApp's action run, or words typed for it
    NoticeButtons.add(context, builder, notice.shownActions, notice.tap, notice.tag, (key, 0), standing = false, mark)
    if (conversation.isEmpty && !drawn)
      NoticeIcon.large(context, LargeIcon.of(notice)).foreach(b => builder.setLargeIcon(b))
    val since = PushAccess.gate.now
    // not what a button or a reply of someone who signed out meanwhile has it show
    val allowed = handlers.allows(notice.tag)
    val post = () => {
      // a conversation's message stacked with its others, its sender's face fetched (off the main thread)
      conversation.foreach(c => ConversationNotices.style(context, notify, builder, c,
        Vector(ConversationLine(c.sender(notice.title), c.senderPicture.getOrElse(""),
          if (notice.body.nonEmpty) notice.body else notice.title, System.currentTimeMillis())),
        key, 0, notice.title, None, Some(group), notice.noticeIcon, notice.noticeColor,
        push => PushAccess.gate.pass(since, allowed)(push())))
      // not with all closed while its faces were fetched (Push.closeAll)
      val posted = PushAccess.gate.pass(since, allowed) {
        try NoticeGroups.post(context, notify, key, 0, notice.set, notice.tag, group, Some(NoticeGroupLook(on,
          importance, notice.noticeIcon, notice.noticeColor, notice.visibility)))(notify.notify(key, 0, builder.build()))
        catch { case t: SecurityException => Platform.log("notification not posted: " + t.getMessage) }
      }
      if (!posted) {
        Platform.log("notice: " + notice.tag + " no longer to be shown, not posted")
        conversation.foreach(c => ConversationNotices.forget(c.id))
      }
    }
    if (conversation.toList.flatMap(ConversationNotices.pictures).forall(u => NoticePicture.ready(context, u))) post()
    else NoticePicture.later("notice: not posted", post)
  }

  /** The activity's new intent: a tap on one of the app's notices runs what it does. */
  def tapped(intent: Intent): Unit =
    if (intent != null) Option(intent.getStringExtra("everyui.notice")).flatMap(k => synchronized(taps.remove(k)))
      .foreach(f => f())

  private def inFront(): Boolean = {
    val state = new ActivityManager.RunningAppProcessInfo
    ActivityManager.getMyMemoryState(state)
    state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
  }
}
