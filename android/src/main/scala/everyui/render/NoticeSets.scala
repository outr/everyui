package everyui.render

import android.app.{Notification, NotificationManager}
import android.content.{Context, Intent}
import android.os.Bundle
import everyui.background.Background
import everyui.push.NoticeSet
import scala.collection.mutable

/** What stands in the shade, for a notification that only updates one shown (`onlyIfShowing`) and for a set of which
  * so many stand at once (`NoticeSet`), a push's and a notice's alike. Each notification of a set carries the set's
  * name and its own (what the app is told it by), so Android is asked what stands (getActiveNotifications) and nothing
  * is lost with the process; `NoticeSetRules` has the rules.
  *
  * Android does not say that the person is typing a reply. It keeps such a notification on the screen itself until
  * they send it or leave it, though the app takes it away, and what they send still reaches the app; one whose reply
  * was sent and not yet answered is never taken away to make room. From Android 15 one replied to has the same mark
  * (`extended`) as one taken away and kept for its reply, until it is posted again: while its reply is not answered,
  * and it was not taken away, it stands. */
private[render] object NoticeSets {
  private val setExtra = "everyui.notice.set"
  private val toldExtra = "everyui.notice.told"
  // Notification.FLAG_LIFETIME_EXTENDED_BY_DIRECT_REPLY (Android 15): replied to and not posted again since, or taken
  // away and shown until its reply is over
  private val extended = 0x00010000

  private val fresh = mutable.Map.empty[(String, Int), NoticeStanding]
  private val gone = mutable.Map.empty[(String, Int), Long]
  private val replying = new NoticeReplying

  /** `set` and the name the app is told it by kept on the notification `builder` makes. */
  def mark(builder: Notification.Builder, set: Option[NoticeSet], told: String): Unit = set.foreach { s =>
    val extras = new Bundle
    extras.putString(setExtra, s.name.trim)
    extras.putString(toldExtra, told)
    builder.addExtras(extras)
  }

  /** Whether a notification is shown as `tag` and `id`. */
  def showing(notify: NotificationManager, tag: String, id: Int): Boolean = synchronized {
    standing(notify).exists(s => s.tag == tag && s.id == id)
  }

  /** Room made for the notification `tag` and `id` in its `set`: the oldest over its most taken away and the app told
    * of each (`NoticeGroups.post`, which posts it then). */
  def room(context: Context, notify: NotificationManager, tag: String, id: Int, set: Option[NoticeSet]): Unit =
    synchronized {
      set.foreach { s =>
        NoticeSetRules.leaving(standing(notify), s, (tag, id), replying.all).foreach(n => fold(context, notify, n))
      }
    }

  /** The notification `tag` and `id` was posted: one of `set`, told by `told`, and of `group`, or its `head`. */
  def posted(tag: String, id: Int, set: Option[NoticeSet], told: String, group: String,
             head: Option[NoticeHead]): Unit = synchronized {
    gone.remove((tag, id))
    fresh((tag, id)) = NoticeStanding(tag, id, System.currentTimeMillis(), set.map(_.name.trim).getOrElse(""), told,
      group, head)
    replying.changed((tag, id))
  }

  /** The notification `tag` and `id` was taken away. */
  def left(tag: String, id: Int): Unit = synchronized {
    replying.changed((tag, id))
    fresh.remove((tag, id))
    gone((tag, id)) = System.currentTimeMillis()
  }

  /** Everything taken away but what says that something runs (`NoticeSetRules.stays`): what Android shows, and what was
    * posted just now, which it may not show yet. */
  def clear(notify: NotificationManager): Unit = synchronized {
    val shown = try notify.getActiveNotifications.toList
      .filter(s => !NoticeSetRules.stays(s.getNotification.flags, s.getNotification.category))
      .map(s => (Option(s.getTag).getOrElse(""), s.getId))
    catch { case t: Throwable =>
      Platform.logError("notice: what is shown not read", t)
      Nil
    }
    (shown ++ fresh.keys.toList).distinct.foreach { (tag, id) =>
      if (tag.nonEmpty) notify.cancel(tag, id) else notify.cancel(id)
      left(tag, id)
    }
  }

  /** The notification `tag` and `id` was posted again as it is, or is one that counts in nothing here (an ongoing
    * notice's), posted or taken away. */
  def changed(tag: String, id: Int): Unit = synchronized(replying.changed((tag, id)))

  /** A reply typed into the notification `at` (its tag and id) is on its way to the app: its number, for `replied`. */
  def reply(at: (String, Int)): Long = synchronized(replying.begin(at))

  /** The reply `n` was answered: whether its notification is as it was, neither posted again nor taken away since. */
  def replied(n: Long): Boolean = synchronized(replying.end(n))

  private def standing(notify: NotificationManager): List[NoticeStanding] = all(notify).filter(!_.over)

  /** What stands, the heads of groups among it, and what Android shows still only for a reply being typed (`over`). */
  def all(notify: NotificationManager): List[NoticeStanding] = synchronized {
    val now = System.currentTimeMillis()
    fresh.filterInPlace((_, p) => NoticeSetRules.recent(p.posted, now))
    gone.filterInPlace((_, t) => NoticeSetRules.recent(t, now))
    val active = try notify.getActiveNotifications.toList
      .map { s =>
        val n = s.getNotification
        val tag = Option(s.getTag).getOrElse("")
        NoticeStanding(tag, s.getId, s.getPostTime, n.extras.getString(setExtra, ""), n.extras.getString(toldExtra, ""),
          Option(n.getGroup).getOrElse(""), NoticeGroups.read(n, tag),
          (n.flags & extended) != 0 && !replying.spins((tag, s.getId)))
      }
    catch { case t: Throwable =>
      Platform.logError("notice: what is shown not read", t)
      Nil
    }
    NoticeSetRules.standing(active, fresh.values.toList, gone.toMap, now)
  }

  // one of a set taken away to make room, and the app told: by a broadcast, so its process is held while it answers
  private def fold(context: Context, notify: NotificationManager, n: NoticeStanding): Unit = try {
    if (n.tag.nonEmpty) {
      notify.cancel(n.tag, n.id)
      ConversationNotices.closed(notify, n.tag)
    }
    else notify.cancel(n.id)
    left(n.tag, n.id)
    if (n.told.nonEmpty && Background.supported)
      context.sendBroadcast(new Intent(context, classOf[BackgroundReceiver]).setAction(BackgroundAccess.foldedIntent)
        .putExtra(BackgroundAccess.noticeExtra, n.told).putExtra(BackgroundAccess.setExtra, n.set))
  }
  catch { case t: Throwable => Platform.logError("notice: " + n.told + " of " + n.set + " not taken away", t) }
}
