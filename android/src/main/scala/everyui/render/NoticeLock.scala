package everyui.render

import everyui.push.NoticeVisibility

/** What a push's notification shows on a locked screen (`PushMessage.visibility`), apart from Android's classes so that
  * it is checked on the JVM (NoticeImageSpec): its level, `Notification.visibility`'s, and the words of the public
  * version a private one is posted with. */
private[render] object NoticeLock {
  /** Notification.VISIBILITY_PUBLIC, VISIBILITY_PRIVATE and VISIBILITY_SECRET, as the framework numbers them. */
  val publicLevel: Int = 1
  val privateLevel: Int = 0
  val secretLevel: Int = -1

  /** The level of `visibility`, None where the push names none (the platform's default, left as it is). */
  def level(visibility: Option[NoticeVisibility]): Option[Int] = visibility.map {
    case NoticeVisibility.PublicNotice => publicLevel
    case NoticeVisibility.SecretNotice => secretLevel
    case _ => privateLevel
  }

  /** The title and words of the public version a private notification is posted with: its public title and body, else
    * the app's name (`app`) and `fallback` ("New notification"), so the message's own words never show while the
    * device is locked. None for any other, which has none. */
  def publicVersion(visibility: Option[NoticeVisibility], app: String, fallback: String): Option[(String, String)] =
    visibility match {
      case Some(p: NoticeVisibility.PrivateNotice) =>
        Some((NoticeVisibility.publicTitle(p, app), NoticeVisibility.publicBody(p, fallback)))
      case _ => None
    }
}
