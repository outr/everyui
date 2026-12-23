package everyui.markdown

import everyui.spatial.Rect

/** Where a passage is drawn on one line (`MarkdownView.passageBoxes`): its letters' box, in pixels from the view's top
  * left corner, and whether the line reads right to left (`rightToLeft`). */
final case class PassageBox(x: Double, y: Double, width: Double, height: Double, rightToLeft: Boolean = false) {
  /** Where the passage ends on this line, across it: the box's right edge, or its left where the line reads right to
    * left. The last box's is the passage's end, where something of the app's can be hung after it. */
  def end: Double = if (rightToLeft) x else x + width

  /** Where the passage starts on this line, across it. */
  def start: Double = if (rightToLeft) x + width else x

  /** The box alone. */
  def rect: Rect = Rect(x, y, width, height)
}
