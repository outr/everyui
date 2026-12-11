package everyui.emoji

/** One conversion typing made (`Emoji.convertTyped`): at `at`, the words typed there (`typed`: `:)`, `:tada:`) became
  * `emoji`, and `after` is what was typed straight after them and came with them (the space or the new line that
  * closed a face; nothing for a name, closed by its own colon). A Backspace straight after takes it back, and a spot
  * taken back is never converted again. */
case class EmojiConversion(at: Int, typed: String, emoji: String, after: String = "")
