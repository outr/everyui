package everyui.push

/** A picture inside a message's notification, as a messaging app shows a photo it was sent: a push's "noticeImage"
  * (an http or https URL) and "noticeImageType" (its type, where the server knows it: image/jpeg, image/png,
  * image/webp or image/gif), or `PushMessage.picture`, written to those keys and read back from them. Unlike
  * "noticePicture", a face beside the words, it is shown large: on Android in the conversation's message (MessagingStyle)
  * or under the words of a plain notification (BigPictureStyle), and on the web as the notification's image where the
  * browser shows one.
  *
  * The phone fetches it as it fetches the faces, with a plain GET and no sign-in, so the server hands a signed link that
  * lasts a few minutes. Past `NoticeImage.most` bytes, of a type other than the four, late or not there, the
  * notification is shown without it. */
case class NoticeImage(url: String, mimeType: Option[String] = None) {
  /** Whether the device fetches it: an http or https URL with a host. */
  def fetchable: Boolean = PushMessage.fetchable(url)

  /** The type its key names, where it is one of the four (`NoticeImage.typeNamed`). */
  def namedType: Option[String] = mimeType.flatMap(NoticeImage.typeNamed)

  /** The keys and values it is sent with. */
  def fields: Map[String, String] =
    Map(NoticeImage.urlKey -> url, NoticeImage.typeKey -> mimeType.getOrElse("")).filter((_, v) => v.nonEmpty)
}

object NoticeImage {
  /** The key of its URL. */
  val urlKey: String = "noticeImage"
  /** The key of its type. */
  val typeKey: String = "noticeImageType"
  /** The keys it is sent with. */
  val keys: Set[String] = Set(urlKey, typeKey)

  /** The types a device shows: a GIF as its first frame. */
  val types: List[String] = List("image/jpeg", "image/png", "image/webp", "image/gif")

  /** The most bytes a picture may be: past it the device stops reading and shows the notification without it. */
  val most: Int = 8 * 1024 * 1024

  /** The picture a push's keys name: one where "noticeImage" is not blank, its type where "noticeImageType" names any. */
  def of(data: Map[String, String]): Option[NoticeImage] = {
    val url = data.getOrElse(urlKey, "").trim
    val named = data.getOrElse(typeKey, "").trim
    if (url.isEmpty) None else Some(NoticeImage(url, if (named.isEmpty) None else Some(named)))
  }

  /** The type `text` names, where it is one of `types`: in any case, around spaces, with any parameters after a ';'
    * left off, and "image/jpg" and "image/pjpeg" read as JPEG, as servers write them. None for anything else. */
  def typeNamed(text: String): Option[String] = {
    val cut = text.indexOf(';')
    val bare = (if (cut >= 0) text.substring(0, cut) else text).trim.toLowerCase
    val named = if (bare == "image/jpg" || bare == "image/pjpeg") "image/jpeg" else bare
    if (types.contains(named)) Some(named) else None
  }
}
