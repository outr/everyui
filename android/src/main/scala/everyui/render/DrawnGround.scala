package everyui.render

/** What a node's view paints of its own that `Overlap` reads, set by its node as it changes: whether it paints a ground
  * (`RenderNode.paintBackground`: a fill, a gradient or an edge that shows, not a rounded box drawn clear) and whether
  * it is blurred (`RenderNode.setBlur`), which spreads what it draws past its box. Its background drawable alone cannot
  * say: a box rounded with nothing in it is a clear drawable, kept for the outline that cuts it. */
trait DrawnGround {
  private[render] var grounded: Boolean = false
  private[render] var blurred: Boolean = false
}
