package everyui.render

import android.app.{ActivityManager, Notification, NotificationManager, PendingIntent}
import android.content.Intent
import android.os.Build
import everyui.Permission
import everyui.push.{ConversationLine, LargeIcon, Notice, NoticeImportance}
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
  * actions are buttons (`Notice.shownActions`): one that opens the app is its launch with the path, as an ongoing
  * notice's is (`OngoingNotices.pending`), one that runs an action a broadcast to `BackgroundReceiver`, which runs the
  * app's `BackgroundApp.onNoticeAction` with the notice's tag, open or closed; either takes the notice away. */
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

  def supported(): Boolean = !Platform.remoteNavigation()

  /** Read again whenever the app comes back to the front, from the settings or anywhere else. */
  lazy val permission: Var[Permission] = {
    val state = Var[Permission](read())
    Platform.onResume(() => state @= read())
    state
  }

  private def manager: NotificationManager = Host.activity.getSystemService(classOf[NotificationManager])

  private def read(): Permission =
    if (!supported()) Permission.Refused
    else if (Build.VERSION.SDK_INT >= 33 && !Permissions.held(notifications)) Permissions.state(notifications)
    else if (NoticeChannels.enabled(manager)) Permission.Granted
    else Permission.Refused

  def ask(): Unit =
    if (supported() && Build.VERSION.SDK_INT >= 33) Permissions.ask(notifications)(_ => permission @= read())
    else permission @= read()

  private val taps = mutable.LinkedHashMap.empty[String, () => Unit]
  private var shown = 0

  def show(notice: Notice, onClick: () => Unit): Unit =
    if (supported() && read() == Permission.Granted && !(notice.onlyWhenHidden && inFront())) {
      shown += 1
      val key = if (notice.tag.nonEmpty) "tag:" + notice.tag else "n" + shown
      taps.remove(key)
      taps(key) = onClick
      while (taps.size > 100) taps.remove(taps.head._1)
      val context = Host.activity
      val notify = manager
      val (on, named, level) = channelOf(notice.importance)
      NoticeChannels.ensure(notify, on, PushCopy.word(named), NoticeChannels.level(level))
      val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
        .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("everyui.notice", key)
      val builder = NoticeChannels.builder(context, on, notice.importance)
        .setSmallIcon(NoticeIcon.small(context, notice.noticeIcon))
        .setContentTitle(notice.title)
        .setContentText(notice.body)
        .setStyle(new Notification.BigTextStyle().bigText(notice.body))
        .setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(context, key.hashCode, launch,
          PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
      notice.noticeColor.foreach(c => builder.setColor(NoticeIcon.argb(c)))
      // its buttons: the app opened at a path, or its BackgroundApp's action run; either takes the notice away
      val small = NoticeIcon.of(context)
      notice.shownActions.zipWithIndex.foreach { (a, i) =>
        builder.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(context, small),
          a.label, OngoingNotices.pending(context, notice.tag, a.tap, OngoingNotices.code(key, i + 1), Some(key))).build())
      }
      val conversation = notice.conversation.filter(_ => ConversationNotices.supported)
      if (conversation.isEmpty) NoticeIcon.large(context, LargeIcon.of(notice)).foreach(b => builder.setLargeIcon(b))
      val post = () => {
        // a conversation's message stacked with its others, its sender's face fetched (off the main thread)
        conversation.foreach(c => ConversationNotices.style(context, notify, builder, c,
          Vector(ConversationLine(c.sender(notice.title), c.senderPicture.getOrElse(""),
            if (notice.body.nonEmpty) notice.body else notice.title, System.currentTimeMillis())),
          key, 0, notice.title, None, None, notice.noticeIcon, notice.noticeColor))
        try notify.notify(key, 0, builder.build())
        catch { case t: SecurityException => Platform.log("notification not posted: " + t.getMessage) }
      }
      if (conversation.toList.flatMap(ConversationNotices.pictures).forall(u => NoticePicture.ready(context, u))) post()
      else NoticePicture.later("notice: not posted", post)
    }

  /** The activity's new intent: a tap on one of the app's notices runs what it does. */
  def tapped(intent: Intent): Unit =
    if (intent != null) Option(intent.getStringExtra("everyui.notice")).flatMap(taps.remove).foreach(f => f())

  private def inFront(): Boolean = {
    val state = new ActivityManager.RunningAppProcessInfo
    ActivityManager.getMyMemoryState(state)
    state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
  }
}
