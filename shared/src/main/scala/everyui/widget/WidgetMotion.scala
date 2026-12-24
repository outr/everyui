package everyui.widget

/** How a part of a notice's own look moves as it is first drawn (`WidgetNode.Animated`, Android's, 0.1.111). A side is the
  * start or the end of the line, so it is the other hand's in a language written from right to left. */
enum WidgetMotion {
  /** In from the start side, from the end side, or up from below: a column's parts one after another, anything else as
    * one. Forward to a list or an item is from the end, back from it from the start. */
  case FromStart, FromEnd, FromBelow
  /** Grown from nothing in its place, a little past its size and back: a tick, an icon. */
  case Pop
  /** Thrown off past the end side, fading, its place kept empty: a row done with. The next drawing leaves it out. */
  case Leave
  /** A column drawn without a part it had: the parts from place `at` on (counted among all of the column's, a heading
    * too) begin one of their own heights lower and rise to where they stand, while `ghost`, the part that went, folds up
    * and fades where the first of them comes to. What is above keeps still. Nothing moves where nothing follows the
    * place, or in what is no column. */
  case Close(at: Int, ghost: WidgetNode)
}

object WidgetMotion {
  /** Whether `motion` moves a column's parts, each by itself, rather than the column as one. */
  def parted(motion: WidgetMotion): Boolean = motion match {
    case FromStart | FromEnd | FromBelow => true
    case Close(_, _) => true
    case _ => false
  }
}
