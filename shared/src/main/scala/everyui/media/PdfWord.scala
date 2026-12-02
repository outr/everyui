package everyui.media

/** A word on a page, as a renderer reads it: its text and its box in points from the page's top left. A page's words
  * come in reading order, which is the order a selection runs in. */
case class PdfWord(text: String, left: Double, top: Double, width: Double, height: Double) {
  def contains(x: Double, y: Double): Boolean = x >= left && x <= left + width && y >= top && y <= top + height
}
