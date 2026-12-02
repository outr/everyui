package everyui.markdown

import reactify.*

/** A fenced code block an app draws itself (`Markdown.blocks`): its `language` (the fence's first word), its `code`,
  * which follows the block as an answer streams in, the `width` it is drawn at, and whether the words about it read
  * right to left. */
final class Fence(val language: String, val code: Val[String], val width: Val[Double], val rightToLeft: Boolean)
