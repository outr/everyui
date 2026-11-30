package everyui.render

import android.app.{ActivityManager, Notification, NotificationManager, PendingIntent}
import android.content.Intent
import android.os.Build
import everyui.Permission
import everyui.push.{ConversationLine, LargeIcon, Notice}
import reactify.*

import scala.collection.mutable

/** Notifications the app shows itself (`Platform.showNotice`), on the channel push notifications use ("everyui.push",
  * "Notifications"), so the person has one switch for both. A tag is the notification's tag, so a later one with the
  * same tag replaces it. A tap brings the app to the front with the notice's key, and the activity's new intent runs
  * what the tap does ([[tapped]]); one tapped after the app was closed only opens it. Not on a television, which shows
  * no notifications of this kind; Android 13 and later ask the person first (POST_NOTIFICATIONS in the manifest). A notice
  * of a conversation (`Notice.conversation`) is posted as the conversation's, stacked with its recent messages
  * (`ConversationNotices`). */
object Notices {
  private val channel = "everyui.push"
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
      NoticeChannels.ensure(notify, channel, PushCopy.word("system.notifications"),
        NotificationManager.IMPORTANCE_DEFAULT)
      val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
        .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("everyui.notice", key)
      val builder = NoticeChannels.builder(context, channel, NotificationManager.IMPORTANCE_DEFAULT)
        .setSmallIcon(NoticeIcon.small(context, notice.noticeIcon))
        .setContentTitle(notice.title)
        .setContentText(notice.body)
        .setStyle(new Notification.BigTextStyle().bigText(notice.body))
        .setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(context, key.hashCode, launch,
          PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
      notice.noticeColor.foreach(c => builder.setColor(NoticeIcon.argb(c)))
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
