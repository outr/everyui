package everyui.push

/** One message of a conversation as Android stacks it (`ConversationStore`): who sent it and their picture's URL ("" for
  * none), its words, when it came (milliseconds since 1970), whether the person using the device sent it (`me`: a
  * reply typed into the notification), and the picture inside it (`PushMessage.picture`) where it carries one that
  * came in time: `image` the name of the file the device keeps it in, `imageType` its type ("" for none). */
case class ConversationLine(sender: String, picture: String, text: String, time: Long, me: Boolean = false,
                            image: String = "", imageType: String = "") {
  /** It as text, which `ConversationLine.decoded` reads back: kept on the notification, so the conversation is
    * rebuilt from what Android shows when the app's process is new. A line with no picture is written as it was before
    * pictures, five items. */
  def encoded: String = {
    val first = List(PushJson.quote(sender), PushJson.quote(picture), PushJson.quote(text), time.toString,
      if (me) "true" else "false")
    val all = if (image.isEmpty) first else first ::: List(PushJson.quote(image), PushJson.quote(imageType))
    all.mkString("[", ",", "]")
  }
}

object ConversationLine {
  /** `message`'s line, come at `time`: its sender (`PushConversation.sender`), their picture, and its body (its title
    * where it has none), as plain words. */
  def of(message: PushMessage, time: Long): ConversationLine = {
    val c = message.conversation
    val sender = c.map(_.sender(message.shownTitle)).getOrElse(message.shownTitle)
    ConversationLine(sender, c.flatMap(_.senderPicture).getOrElse(""),
      if (message.body.nonEmpty) message.shownBody else message.shownTitle, time)
  }

  /** `message`'s line with the picture inside it, kept in the file `image` of type `imageType`: its words its body,
    * else `sentPicture` ("Sent a picture"; `PushMessage.pictureText`). */
  def withImage(message: PushMessage, time: Long, image: String, imageType: String,
                sentPicture: String): ConversationLine =
    of(message, time).copy(text = message.pictureText(sentPicture), image = image, imageType = imageType)

  /** A reply the person typed, at `time`. */
  def reply(text: String, time: Long): ConversationLine = ConversationLine("", "", text, time, me = true)

  /** A line `encoded` wrote; None for anything else. */
  def decoded(text: String): Option[ConversationLine] = PushJson.parse(text) match {
    case Some(items: Vector[?]) if items.length == 5 || items.length == 7 =>
      (items(0), items(1), items(2), items(3), items(4)) match {
        case (sender: String, picture: String, words: String, time: Double, me: Boolean) =>
          val line = ConversationLine(sender, picture, words, time.toLong, me)
          if (items.length == 5) Some(line)
          else (items(5), items(6)) match {
            case (image: String, imageType: String) => Some(line.copy(image = image, imageType = imageType))
            case _ => None
          }
        case _ => None
      }
    case _ => None
  }
}
