package everyui.push

/** What the app makes of a data push it may show in its own words (`BackgroundApp.onPushNotice`): a push its server
  * could not word, an end-to-end encrypted conversation's message that carries only what to fetch or decrypt, which
  * the device turns into the notice a messaging app shows ("Ann", "Lunch on Friday?"), as Signal and WhatsApp do.
  * `NoticeOf(message)` shows `message` as a push the server had sent with those words would be shown (its
  * conversation, its buttons, a reply typed into it heard by `onPushReply`); `NoNotice` shows nothing (a message read
  * elsewhere meanwhile); `StandInNotice` shows the push's stand-in at once (it could not be decrypted). Its cases'
  * names are their own, since a Roku channel's type names are global. (0.1.98) */
sealed trait DataPushNotice

object DataPushNotice {
  /** `message` shown, completed by the push where it names no tag, path or group of its own (`completed`). */
  case class NoticeOf(message: PushMessage) extends DataPushNotice
  /** Nothing shown. */
  case object NoNotice extends DataPushNotice
  /** The push's stand-in shown (`standIn`): what the app had to show could not be made. */
  case object StandInNotice extends DataPushNotice

  /** The key a data push asks for its stand-in with (`"noticeStandIn": "true"`): shown on Android where the app's
    * answer does not come in time, or comes as `StandInNotice` or a notice with nothing to show, so that a push whose
    * words the server could not send still says something. */
  val standInKey: String = "noticeStandIn"

  /** Whether `sent` (a push's keys as sent) asks for its stand-in where the app shows nothing of its own in time. */
  def wantsStandIn(sent: Map[String, String]): Boolean = sent.getOrElse(standInKey, "").trim == "true"

  /** The push a data push stands in as: its own keys as a notification (less `dataOnly`, `noticeStandIn` and `close`),
    * titled with its own title, else `title` (the app's name), and with its own body, else `body` ("New
    * notification") where it had neither. Its tag, path, buttons and conversation are as it sent them, so a reply
    * typed into the stand-in still reaches `onPushReply` with the push's data. */
  def standIn(sent: Map[String, String], title: String, body: String): PushMessage = {
    val keys = sent.filter((k, _) => k != PushMessage.dataOnlyKey && k != standInKey && k != "close")
    val shown = PushMessage.of(keys)
    val worded = shown.title.nonEmpty || shown.body.nonEmpty
    shown.copy(title = if (shown.title.nonEmpty) shown.title else title,
      body = if (worded) shown.body else body)
  }

  /** `message` with the tag, path and group of `sent` (the data push it was made from) where it names none of its own:
    * the server's tag for the conversation stays the one a later message or a close (`{"close": tag}`) finds.
    * Where the push names who it is for (`onlyFor`), so does the message, whatever it said itself. */
  def completed(sent: Map[String, String], message: PushMessage): PushMessage = {
    val some = (k: String) => Some(sent.getOrElse(k, "").trim).filter(_.nonEmpty)
    message.copy(tag = message.tag.orElse(some("tag")), path = message.path.orElse(some("path")),
      group = message.group.orElse(some("group")),
      onlyFor = Some(sent.getOrElse(PushMessage.onlyForKey, "")).filter(_.nonEmpty).getOrElse(message.onlyFor))
  }

  /** Whether `message` has anything to show: a title, a body or a picture inside it. */
  def worded(message: PushMessage): Boolean = message.title.nonEmpty || message.body.nonEmpty || message.picture.nonEmpty

  /** What is shown for the data push `sent` once the app has answered (`answer`; None where it did not in time): its
    * notice completed by the push (`completed`); nothing for `NoNotice`; the stand-in (`standIn`, with `title` and
    * `body` where the push has none) for `StandInNotice` or a notice with nothing to show; and where it did not
    * answer, the stand-in where the push asks for one (`wantsStandIn`), else nothing, as before 0.1.98. */
  def shown(sent: Map[String, String], answer: Option[DataPushNotice], title: String, body: String): Option[PushMessage] =
    answer match {
      case None => if (wantsStandIn(sent)) Some(standIn(sent, title, body)) else None
      case Some(a) => a match {
        case NoticeOf(m) if worded(m) => Some(completed(sent, m))
        case NoNotice => None
        case _ => Some(standIn(sent, title, body))
      }
    }
}
