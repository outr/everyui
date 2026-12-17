package everyui.chat

/** An answer the person can give a message with one press (`ChatEntry.Message.replies`): a chip under the bubble
  * saying `label`, which runs `action` when pressed. Chips of the same `group` answer the same question: a message
  * asking several shows each group under its own caption (the group's words), in the order the groups first appear.
  * `full` is the answer in full where the label is a short name for it ("Gain the unit-rule check and the ..." under
  * "Unit rule"): what a screen reader hears in the label's place, and the chip's tooltip with a fine pointer; the chip
  * still says, and is as wide as, its label. */
case class QuickReply(label: String, action: () => Unit, group: Option[String] = None, full: Option[String] = None)

object QuickReply {
  /** What a screen reader hears of `reply`: "Reply: Yes", or "Reply to Shall I start?: Yes" in a group, its `full`
    * words in the label's place where it has them. */
  def said(reply: QuickReply): String = {
    val words = reply.full.getOrElse(reply.label)
    reply.group match {
      case Some(g) => ChatWords.quickReplyTo(g, words)
      case None => ChatWords.quickReply(words)
    }
  }

  /** What `reply`'s chip's tooltip says, with a fine pointer: its `full` words where they are not its label, else
    * nothing. */
  def tip(reply: QuickReply): String = reply.full.filter(_ != reply.label).getOrElse("")
}
