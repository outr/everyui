package everyui.emoji

/** What a change to a field came to (`Emoji.convertTyped`): its words (`text`) and where the caret goes (`caret`),
  * the conversion the change made (`converted`, which a Backspace straight after takes back), the spots taken back
  * (`undone`, never converted again), and the stretches pasted (`pasted`, never converted, nor sent as emoji). It is
  * handed back to the next call, which reads `converted`, `undone` and `pasted` from it. */
case class EmojiTyped(text: String, caret: Int, converted: Option[EmojiConversion] = None,
                      undone: Vector[EmojiConversion] = Vector.empty, pasted: Vector[PastedSpan] = Vector.empty)

object EmojiTyped {
  /** Nothing typed yet: what the first call is handed. */
  val none: EmojiTyped = EmojiTyped("", 0)
}
