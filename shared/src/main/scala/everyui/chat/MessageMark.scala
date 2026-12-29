package everyui.chat

/** A small mark beside a message's time, or under its bubble (`Transcript.markPlace`), saying how far it has come (`ChatEntry.Message.mark`): its `stage`, drawn as
  * one glyph (a clock, a check, a check in a circle, a check in a filled one), and `words`, what it means whole in the app's own words ("Read,
  * 2:14 PM", "Read by Ann and Bo; delivered to Cy"): the tip on it, and what a screen reader hears with the message's
  * time. `moving` while it is still on its way to where it will stay, which only the app knows: its glyph moves in its
  * place until a mark without it is set. */
final case class MessageMark(stage: MessageStage, words: String, moving: Boolean = false)
