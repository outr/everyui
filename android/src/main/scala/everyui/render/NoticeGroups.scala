package everyui.render

import android.app.{Notification, NotificationManager, PendingIntent}
import android.content.{Context, Intent}
import android.os.{Build, Bundle, Handler, Looper}
import everyui.background.Background
import everyui.push.NoticeSet

/** The heads of the app's groups of notifications. Android 16 and later fold an app's notifications together by
  * themselves, but for those of a group that has a head (a group summary), so each group EveryUI posts into has one:
  * a server's summary push where there is one, else one of EveryUI's own, posted just before the first of the group
  * and taken away with the last (`NoticeGroupRules`).
  *
  * EveryUI's own says nothing: no title, no words, no time. Android shows a group of one as that one alone, its head
  * unseen (Android 7 to 11 hold the head back, 12 and later leave it out), and of two or more as one card of their
  * lines. It never sounds (its group's own do), looks as the latest of its group does, and is on its channel, so the
  * group stands among the silent ones or the others as they would. Before Android 7, which shows a group's head in
  * place of the group, there is none.
  *
  * Whether a group has any left is asked of Android, never remembered, as each thing happens that may take one away:
  * the app or a push closing it, a press on it, its set making room, and, with the app's process gone, its delete
  * intent (`leaving`: a swipe, or its time run out), by a receiver of the app's, where its manifest has either
  * (`BackgroundReceiver`, `NoticeFilesReceiver`). Android's shade takes the head away itself with the last one swiped
  * or pressed; what is missed all the same goes as the app next opens or posts. */
private[everyui] object NoticeGroups {
  /** A notification of a group gone, as its receiver hears it. */
  val leftAction = "everyui.notice.LEFT"
  private val ownExtra = "everyui.notice.head"
  private val namedExtra = "everyui.notice.head.named"
  private val channelExtra = "everyui.notice.head.channel"
  private val levelExtra = "everyui.notice.head.level"
  private val lookExtra = "everyui.notice.head.look"
  // how long after a press Android has taken the notification away, and its group is looked at again
  private val pressed = 1500L
  private lazy val main = new Handler(Looper.getMainLooper)

  /** Whether groups have heads here: Android 7 and later. */
  def supported: Boolean = Build.VERSION.SDK_INT >= 24

  /** `send` run, which posts the notification `tag` and `id`, one of `group` ("" for none; `None` for the look of a
    * group's own summary, which needs no head): the oldest of its `set` over its most taken away first, its group's
    * head posted where it has none that does, and the heads of groups that have none left taken away. */
  private[render] def post(context: Context, notify: NotificationManager, tag: String, id: Int, set: Option[NoticeSet],
                           told: String, group: String, look: Option[NoticeGroupLook])(send: => Unit): Unit =
    NoticeSets.synchronized {
      NoticeSets.room(context, notify, tag, id, set)
      try {
        for (l <- look if supported && group.nonEmpty) head(context, notify, group, l)
        send
        NoticeSets.posted(tag, id, set, told, group,
          if (look.isEmpty && group.nonEmpty) Some(NoticeHead(own = false, named = told)) else None)
      }
      // the group it was in before, or this one where it was not posted
      finally settle(context)
    }

  private def head(context: Context, notify: NotificationManager, group: String, look: NoticeGroupLook): Unit = {
    val level = if (Build.VERSION.SDK_INT >= 26)
        Option(notify.getNotificationChannel(look.channel)).map(_.getImportance)
          .getOrElse(NoticeChannels.level(look.importance))
      else NoticeChannels.level(look.importance)
    val child = NoticeHead(own = true, channel = look.channel, level = level, look = look.words)
    NoticeGroupRules.needed(NoticeSets.all(notify), group, child).foreach { h =>
      val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
        .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
      val tag = NoticeGroupRules.headTag(group)
      val extras = new Bundle
      extras.putBoolean(ownExtra, true)
      extras.putString(channelExtra, h.channel)
      extras.putInt(levelExtra, h.level)
      extras.putString(lookExtra, h.look)
      val builder = NoticeChannels.builder(context, h.channel, h.level)
        .setSmallIcon(NoticeIcon.small(context, look.icon))
        .setGroup(group)
        .setGroupSummary(true)
        .setShowWhen(false)
        .setOnlyAlertOnce(true)
        // as its group's are, or Android's shade leaves it behind when the last of them is pressed
        .setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(context, tag.hashCode, launch,
          PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
        .addExtras(extras)
      look.color.foreach(c => builder.setColor(NoticeIcon.argb(c)))
      if (Build.VERSION.SDK_INT >= 26) builder.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
      NoticeCover(context, builder, look.visibility, h.channel, look.importance, look.icon, look.color)
      notify.notify(tag, NoticeGroupRules.headId, builder.build())
      NoticeSets.posted(tag, NoticeGroupRules.headId, None, "", group, Some(h))
    }
  }

  /** The server's summary `builder` makes kept as the one that goes by the tag `named`, wherever it is posted. */
  private[render] def mark(builder: Notification.Builder, named: String): Unit = {
    val extras = new Bundle
    extras.putString(namedExtra, named)
    builder.addExtras(extras)
  }

  /** Which head the notification `n` is, shown as `tag`; None where it is none. */
  private[render] def read(n: Notification, tag: String): Option[NoticeHead] = {
    val extras = n.extras
    if (extras.getBoolean(ownExtra, false)) Some(NoticeHead(own = true, channel = extras.getString(channelExtra, ""),
      level = extras.getInt(levelExtra, 0), look = extras.getString(lookExtra, "")))
    // (the flag alone would miss one Android 16 folded with the rest, taking its flag)
    else if (extras.containsKey(namedExtra)) Some(NoticeHead(own = false, named = extras.getString(namedExtra, "")))
    else if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) Some(NoticeHead(own = false, named = tag))
    else None
  }

  /** Where the server's summary of `group` that goes by the tag `named` is posted (`NoticeGroupRules.summaryAt`). */
  private[render] def summaryAt(notify: NotificationManager, group: String, named: String,
                                at: (String, Int)): (String, Int) =
    if (supported) NoticeGroupRules.summaryAt(NoticeSets.all(notify), group, named, at) else at

  /** The server's summaries that go by the tag `named`. */
  private[render] def summaries(notify: NotificationManager, named: String): List[NoticeStanding] =
    NoticeGroupRules.summaries(NoticeSets.all(notify), named)

  /** What Android sends as the notification `tag` and `id`, one of a group, goes without a press: heard with the
    * process gone, so its group's head goes with it. None where the app's manifest has no receiver to hear it. */
  private[render] def leaving(context: Context, tag: String, id: Int): Option[PendingIntent] = {
    val receiver: Option[Class[?]] =
      if (!supported) None
      else if (NoticeFiles.provided(context)) Some(classOf[NoticeFilesReceiver])
      else if (Background.supported) Some(classOf[BackgroundReceiver])
      else None
    receiver.map(r => PendingIntent.getBroadcast(context, (tag + "#" + id.toString + "#left").hashCode,
      NoticeFiles.at(new Intent(context, r).setAction(leftAction), tag, id),
      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
  }

  /** A notification gone, as its delete intent says (`leaving`'s, or `NoticeFiles`'): its group's head goes too where
    * it was the last. */
  private[render] def left(context: Context, intent: Intent): Unit = NoticeFiles.atOf(intent).foreach { (tag, id) =>
    NoticeSets.left(tag, id)
    settle(context)
  }

  /** EveryUI's own heads whose group has none left taken away. */
  private[render] def settle(context: Context): Unit = if (supported && context != null) NoticeSets.synchronized {
    val notify = context.getSystemService(classOf[NotificationManager])
    try NoticeGroupRules.ended(NoticeSets.all(notify)).foreach { h =>
      notify.cancel(h.tag, h.id)
      NoticeSets.left(h.tag, h.id)
    }
    catch { case t: Throwable => Platform.logError("notice: a group's head not taken away", t) }
  }

  /** `settle` once Android has taken away the notification pressed, which it does a moment after it sends the press. */
  def settleSoon(context: Context): Unit = if (supported && context != null) {
    val application = context.getApplicationContext
    main.postDelayed(() => settle(application), pressed)
  }
}
