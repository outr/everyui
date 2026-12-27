package everyui.render

import android.app.{Notification, NotificationChannel, NotificationManager, PendingIntent}
import android.content.{Context, Intent}
import android.content.pm.PackageManager
import android.os.Build
import everyui.activity.ServiceRuntime
import everyui.push.{LargeIcon, NoticeTap, OngoingNotice}

/** Ongoing notices (`everyui.push.Ongoing`) on Android: posted from the application's context, so a `BackgroundApp`'s
  * handler with no activity shows, updates and clears them too. Each is ongoing (not swiped away before Android 14),
  * alerts once (an update makes no sound), and is on the app's own channel. A tap that runs an action is an explicit
  * broadcast to `BackgroundReceiver`; one that opens the app is the app's launch with the path, as a widget's is, so
  * no receiver starts an activity (Android 12 forbids it from a notice); its buttons are `NoticeButtons`'. The small icon is the Material icon the notice
  * names (`NoticeIcon`), else the drawable `everyui_notice` where the app's resources have one, the app's icon otherwise;
  * the Material icon is its large icon too, white on a circle of its `noticeColor`.
  * Not on a television, which shows no notices of this kind; Android 13 and later need the person's leave
  * (POST_NOTIFICATIONS). */
object OngoingNotices {
  private val notifications = "android.permission.POST_NOTIFICATIONS"
  private val id = 0x4f4e

  private def tag(key: String): String = "everyui.ongoing:" + key

  def supported(): Boolean = try {
    !ServiceRuntime.context.getPackageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
  }
  catch { case _: IllegalStateException => false }

  private def manager(context: Context): NotificationManager = context.getSystemService(classOf[NotificationManager])

  private def allowed(context: Context): Boolean =
    (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(notifications) == PackageManager.PERMISSION_GRANTED) &&
      NoticeChannels.enabled(manager(context))

  def show(notice: OngoingNotice): Boolean = try {
    val context = ServiceRuntime.context
    if (!allowed(context)) {
      Platform.log("ongoing: " + notice.key + " not shown: the person has not allowed notices")
      false
    }
    else {
      val notify = manager(context)
      val c = notice.channel
      if (Build.VERSION.SDK_INT >= 26) {
        val channel = new NotificationChannel(c.key, c.name, NoticeChannels.level(c.importance))
        if (c.description.nonEmpty) channel.setDescription(c.description)
        channel.setShowBadge(false)
        // made, or its name and description brought up to date: Android keeps the importance it was made with
        notify.createNotificationChannel(channel)
      }
      val builder = NoticeChannels.builder(context, c.key, c.importance)
        .setSmallIcon(NoticeIcon.small(context, notice.noticeIcon))
        .setContentTitle(notice.title)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(false)
        .setCategory(Notification.CATEGORY_STATUS)
        .setDeleteIntent(broadcast(context, BackgroundAccess.dismissedIntent, notice.key, "", Map.empty,
          code(notice.key, -1)))
      notice.noticeColor.foreach(c => builder.setColor(NoticeIcon.argb(c)))
      NoticeIcon.large(context, LargeIcon.of(notice)).foreach(b => builder.setLargeIcon(b))
      if (notice.body.nonEmpty)
        builder.setContentText(notice.body).setStyle(new Notification.BigTextStyle().bigText(notice.body))
      notice.tap.foreach(t => builder.setContentIntent(pending(context, notice.key, t, code(notice.key, 0))))
      NoticeButtons.add(context, builder, notice.shownActions, notice.tap, notice.key, (tag(notice.key), id),
        standing = true, mark = "")
      notify.notify(tag(notice.key), id, builder.build())
      NoticeSets.changed(tag(notice.key), id)
      Platform.log("ongoing: " + notice.key + " shown: " + notice.title)
      true
    }
  }
  catch {
    case t: Throwable =>
      Platform.logError("ongoing: " + notice.key + " not shown", t)
      false
  }

  def clear(key: String): Unit = try {
    manager(ServiceRuntime.context).cancel(tag(key), id)
    NoticeSets.changed(tag(key), id)
    Platform.log("ongoing: " + key + " cleared")
  }
  catch { case t: Throwable => Platform.logError("ongoing: " + key + " not cleared", t) }

  // each of a notice's intents its own request code: Android tells PendingIntents apart by it, not by their extras
  private[render] def code(key: String, part: Int): Int = (key + "#" + part.toString).hashCode

  /** The code of the press `part` of a notice that may be drawn again with another press there: what it does, `said`,
    * is part of it (`NoticeButtonRules`). */
  private[render] def code(key: String, part: Int, said: String): Int = (key + "#" + part.toString + "#" + said).hashCode

  /** What a tap on a notice `key` (its tag) does, as an intent Android sends for it: `cancel` the notification's own
    * tag where the tap takes it away (`Notices`, its buttons: an ongoing notice stays). `identifier`, where it has one,
    * tells it from every other whatever their codes, from Android 10 (`NoticeViews`, a view's taps). `mark` is who is
    * signed in as it is posted, for whom alone an action runs ("" for anyone: `Push.onlyFor`). */
  private[render] def pending(context: Context, key: String, tap: NoticeTap, code: Int,
                              cancel: Option[String] = None, identifier: String = "",
                              mark: String = ""): PendingIntent = tap match {
    case NoticeTap.RunAction(name, args) =>
      broadcast(context, BackgroundAccess.noticeIntent, key, name, args, code, cancel, identifier, mark)
    case NoticeTap.OpenApp(path) =>
      PendingIntent.getActivity(context, code, opening(context, path, cancel, identifier),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
  }

  /** The app's launch at `path`, as a tap on a notice opens it: `cancel` and `identifier` as `pending` has them. */
  private[render] def opening(context: Context, path: String, cancel: Option[String], identifier: String): Intent = {
    val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
      .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
      .putExtra("path", path)
      .putExtra(BackgroundAccess.openedExtra, true)
    LaunchSeal.seal(context, launch)
    cancel.foreach(c => launch.putExtra(BackgroundAccess.cancelExtra, c))
    if (identifier.nonEmpty && Build.VERSION.SDK_INT >= 29) launch.setIdentifier(identifier)
    launch
  }

  /** What Android sends as a plain notice `tag` goes without being pressed (`Notice.tellsDismissal`): the person's
    * swipe, or its time run out, at `deadline` (0 for none), which it says no differently (`BackgroundAccess`). */
  private[render] def dismissed(context: Context, tag: String, code: Int, deadline: Long): PendingIntent =
    PendingIntent.getBroadcast(context, code, new Intent(context, classOf[BackgroundReceiver])
      .setAction(BackgroundAccess.dismissedIntent)
      .putExtra(BackgroundAccess.noticeExtra, tag)
      .putExtra(BackgroundAccess.deadlineExtra, deadline),
      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)

  private def broadcast(context: Context, action: String, key: String, name: String, args: Map[String, String],
                        code: Int, cancel: Option[String] = None, identifier: String = "",
                        mark: String = ""): PendingIntent =
    PendingIntent.getBroadcast(context, code, heard(context, action, key, name, args, cancel, identifier, mark),
      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)

  /** What `BackgroundReceiver` hears of a notice `key`: `action` (`BackgroundAccess.noticeIntent`, `dismissedIntent`), and
    * the app's own action `name` and its `args`. */
  private[render] def heard(context: Context, action: String, key: String, name: String, args: Map[String, String],
                            cancel: Option[String], identifier: String, mark: String): Intent = {
    val intent = new Intent(context, classOf[BackgroundReceiver]).setAction(action)
      .putExtra(BackgroundAccess.noticeExtra, key)
      .putExtra(BackgroundAccess.actionExtra, name)
      .putExtra(BackgroundAccess.argsExtra, BackgroundAccess.bundle(args))
    cancel.foreach(c => intent.putExtra(BackgroundAccess.cancelExtra, c))
    if (mark.nonEmpty) intent.putExtra(BackgroundAccess.forExtra, mark)
    if (identifier.nonEmpty && Build.VERSION.SDK_INT >= 29) intent.setIdentifier(identifier)
    intent
  }
}
