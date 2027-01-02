package everyui.markdown

import everyui.component.Container

/** The room kept in a `MarkdownView` for blocks not made yet (`MarkdownBuild`), as tall as they are guessed to be: empty,
  * of no width, and nothing of what is copied. */
private[markdown] final class MarkdownGap extends Container {
  /** Whether a block it stands for takes all the width there is (code, a table, a line too long for the width), so that
    * the view is as wide now as it will be once the block is made. */
  var fills: Boolean = false

  size.width @= 0.0
  size.height @= 0.0
  copyAs @= "none"

  override def kind: String = "MarkdownGap"
}
