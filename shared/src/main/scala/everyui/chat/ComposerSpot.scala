package everyui.chat

/** The words a [[Composer]]'s caret is in (`ComposerInput.spot`), what its completions are looked for in: the whole
  * message in a box of plain lines, or the block the caret is in in a rich one; `caret` where in them it is, and
  * whether they are the message's start (`first`: a command's "/" counts only there). */
case class ComposerSpot(words: String, caret: Int, first: Boolean)
