package everyui.chat

/** One entry of a transcript as its parts see it (`Transcript.parts`, `MessageView.over` and `under`,
  * `Transcript.messageActions`): the entry itself (`entry`, the app's own data read from it or from a map by its id,
  * so a new look needs no new field), whether it leads its group (`leads`: the avatar, the name and the time), the
  * transcript it is in (none for a `MessageView` made on its own), and how wide it may draw (`width`). */
final class MessageCtx(val entry: ChatEntry, val leads: Boolean, val transcript: Option[Transcript],
                       across: () => Double) {
  /** The entry, where it is a message. */
  def message: Option[ChatEntry.Message] = entry match {
    case m: ChatEntry.Message => Some(m)
    case _ => None
  }

  /** The entry, where it is a tool call. */
  def activity: Option[ChatEntry.Activity] = entry match {
    case a: ChatEntry.Activity => Some(a)
    case _ => None
  }

  /** How wide it may draw: the row's width, less the room kept for the rails. */
  def width: Double = across()

  /** EveryUI's own view of the message, where `Transcript.parts.message` drew it (its default `render`). */
  def view: Option[MessageView] = drawn

  /** The words `m` is copied as: its transcript's (`Transcript.copiedText`), else its text. */
  def copied(m: ChatEntry.Message): String = transcript.map(_.copiedText(m)).getOrElse(m.text())

  // EveryUI's own views as they are made for it, and whether its rail is drawn (the "rail" decorator)
  private[chat] var drawn: Option[MessageView] = None
  private[chat] var activityDrawn: Option[ActivityView] = None
  private[chat] var railed: Boolean = false
  private[chat] var row: Option[ChatRow] = None
}
