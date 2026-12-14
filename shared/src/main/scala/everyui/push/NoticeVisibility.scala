package everyui.push

/** What a notification shows on a locked screen: a push's "visibility" ("public", "private" or "secret"), with
  * "publicTitle" and "publicBody" for what a private one shows instead, or `PushMessage.visibility`. A push that names
  * none is as it always was: the platform's default, which on Android is private, the system's own stand-in shown while
  * locked (the app's name, "Contents hidden") where the person hides what notifications say. Its cases' names are
  * their own, since a Roku channel's type names are global.
  *
  * Android sets it on the notification (`setVisibility`), and for a private one a public version with the words a
  * locked screen shows: the push's public title and body, else the app's name and "New notification", so a message's
  * words never show while the device is locked. A conversation's notification honours it as any other. A browser's
  * notification has no lock-screen setting of the page's: the keys are read there and change nothing. */
sealed trait NoticeVisibility {
  /** The word a push's data names it by. */
  def word: String
}

object NoticeVisibility {
  /** Shown whole on a locked screen. */
  case object PublicNotice extends NoticeVisibility {
    def word: String = "public"
  }

  /** Shown on a locked screen as `publicTitle` and `publicBody`, or, where it names neither, the app's name and "New
    * notification". */
  case class PrivateNotice(publicTitle: Option[String] = None, publicBody: Option[String] = None)
    extends NoticeVisibility {
    def word: String = "private"
  }

  /** Not shown on a locked screen at all. */
  case object SecretNotice extends NoticeVisibility {
    def word: String = "secret"
  }

  /** The key of its word. */
  val key: String = "visibility"
  /** The key of a private notification's title on a locked screen. */
  val titleKey: String = "publicTitle"
  /** The key of a private notification's words on a locked screen. */
  val bodyKey: String = "publicBody"
  /** The keys it is sent with. */
  val keys: Set[String] = Set(key, titleKey, bodyKey)

  /** The visibility a push's keys name: "public", "private" (with "publicTitle" and "publicBody" where they are not
    * blank) or "secret", in any case; None for any other word or none, the platform's default. */
  def of(data: Map[String, String]): Option[NoticeVisibility] = {
    val text = (k: String) => data.getOrElse(k, "").trim
    val some = (k: String) => if (text(k).isEmpty) None else Some(text(k))
    text(key).toLowerCase match {
      case "public" => Some(PublicNotice)
      case "private" => Some(PrivateNotice(some(titleKey), some(bodyKey)))
      case "secret" => Some(SecretNotice)
      case _ => None
    }
  }

  /** The keys and values `visibility` is sent with. */
  def fields(visibility: NoticeVisibility): Map[String, String] = visibility match {
    case PrivateNotice(title, body) =>
      Map(key -> "private", titleKey -> title.getOrElse(""), bodyKey -> body.getOrElse("")).filter((_, v) => v.nonEmpty)
    case other => Map(key -> other.word)
  }

  /** The title of a private notification on a locked screen: its public title, else the app's name (`app`). */
  def publicTitle(visibility: PrivateNotice, app: String): String = visibility.publicTitle.getOrElse(app)

  /** The words of a private notification on a locked screen (`publicTitle`'s): its public body, or `fallback` where it
    * names neither a title nor a body, and none where it names a title alone. */
  def publicBody(visibility: PrivateNotice, fallback: String): String =
    visibility.publicBody.getOrElse(if (visibility.publicTitle.isEmpty) fallback else "")
}
