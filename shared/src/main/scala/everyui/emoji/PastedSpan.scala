package everyui.emoji

/** A stretch of a field's words that came from a paste (`Emoji.convertTyped`'s `pasted`): `length` characters from
  * `at`. What is in it was never typed, so it is never made an emoji, by typing after it or by sending; it follows the
  * words as they change around it, and what is typed inside it is not part of it. */
case class PastedSpan(at: Int, length: Int)
