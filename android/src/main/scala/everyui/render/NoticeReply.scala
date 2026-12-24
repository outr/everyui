package everyui.render

import android.app.{Notification, NotificationManager, PendingIntent, RemoteInput}
import android.content.{Context, Intent}
import android.os.Build
import android.service.notification.StatusBarNotification
import everyui.background.Background

/** Words typed into a notification (Android's RemoteInput), a push's (`PushAccess`) and a notice's (`NoticeButtons`)
  * alike: the field, the intent the system writes the words into, and the words read back. And the end of a notice's
  * reply that the app answered by showing nothing (`settle`): Android spins on a notification replied to until it is
  * posted again or taken away. */
private[render] object NoticeReply {
  // the words, as RemoteInput hands them over
  private val key = "everyui.push.reply"

  /** Whether a notification takes words here: from Android 7, where the app has a `BackgroundApp` to hear them. */
  def supported: Boolean = Build.VERSION.SDK_INT >= 24 && Background.supported

  /** A reply's intent: the system writes the words into it, so mutable, which Android 12 must be told. */
  def flags: Int =
    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
    else PendingIntent.FLAG_UPDATE_CURRENT

  /** The field, `hint` in it while it is empty (`label` where that is ""). */
  def field(hint: String, label: String): RemoteInput =
    new RemoteInput.Builder(key).setLabel(if (hint.nonEmpty) hint else label).build()

  /** The words typed, in an intent of one. */
  def words(intent: Intent): Option[String] =
    Option(RemoteInput.getResultsFromIntent(intent)).flatMap(r => Option(r.getCharSequence(key))).map(_.toString)

  /** The reply `n` (`NoticeSets.reply`), `words` typed into the notification `at`, handled: nothing more where the app
    * posted that again or took it away meanwhile; else it is taken away (`goes`), or posted again as it stands, with no
    * sound. Of a notice whose process has ended since, Android alone has the whole, so it is asked for it. */
  def settle(context: Context, n: Long, at: (String, Int), words: String, goes: Boolean): Unit =
    // nothing else posted meanwhile
    PushAccess.gate.hold {
      if (NoticeSets.replied(n)) try {
        val notify = context.getSystemService(classOf[NotificationManager])
        if (goes) {
          notify.cancel(at._1, at._2)
          NoticeSets.left(at._1, at._2)
          NoticeGroups.settle(context)
        }
        else if (Build.VERSION.SDK_INT >= 24) notify.getActiveNotifications
          .find(s => s.getTag == at._1 && s.getId == at._2).foreach { s =>
            notify.notify(at._1, at._2, again(context, s, words))
            // (nothing new of it but that: what stands is asked of Android)
            NoticeSets.changed(at._1, at._2)
          }
      }
      catch { case t: Throwable => Platform.logError("notice: the one replied to not settled", t) }
    }

  /** The notification `s` as it stands, the reply under it as a push's has it, but under a view the app drew, whose
    * room it would take. It goes when it was to go (`Notice.timeoutAfter`), not later. */
  private def again(context: Context, s: StatusBarNotification, words: String): Notification = {
    val shown = s.getNotification
    val drawn = shown.contentView != null || shown.bigContentView != null
    val builder = Notification.Builder.recoverBuilder(context, shown).setOnlyAlertOnce(true)
    if (!drawn && words.nonEmpty) builder.setRemoteInputHistory(Array[CharSequence](words))
    if (Build.VERSION.SDK_INT >= 26 && shown.getTimeoutAfter > 0L)
      builder.setTimeoutAfter(math.max(1L, s.getPostTime + shown.getTimeoutAfter - System.currentTimeMillis()))
    builder.build()
  }
}
