package everyui.layout

import everyui.component.{Component, Container}
import everyui.event.Key
import everyui.i18n.Direction

/** Top to bottom, each child at the start edge (the left, or the right in a right-to-left language); with `center`,
  * each child centred on the widest (or on the container's own width, when it has one). A container given its
  * width before its layout keeps it; one given its layout first follows its widest child, until it is given a width
  * (then it is the container's own, as if given first). A child with a `flex` (`Component.flex`) is given the height
  * the others leave, where the column has a height of its own: a body under a header, which shrinks as the header
  * grows. */
case class VerticalLayout(spacing: Double = 0.0, center: Boolean = false) extends Layout {
  override def fitsWidth(): Boolean = true

  /** Up and Down along the column; Left and Right leave it. */
  override def neighbour(container: Container, children: Vector[Component], from: Component, direction: Key): Option[Component] =
    if (direction == Key.ArrowDown) Neighbours.along(children, from, 1)
    else if (direction == Key.ArrowUp) Neighbours.along(children, from, -1)
    else None

  override def layout(container: Container, children: Vector[Component]): Unit = {
    val pad = container.padding()
    // the room left down a column with a height of its own, to the children with a `flex`
    val shared = Layout.share(container, children, spacing, across = false)
    var widest = 0.0
    var i = 0
    while (i < children.size) {
      val child = children(i)
      if (!child.roomless && child.size.width() > widest) widest = child.size.width()
      i += 1
    }
    // within the widest child when the container follows its children, else within its own width (given before its
    // layout or after it)
    val inner = if (container.widthIsRun) widest else container.size.width() - pad * 2.0
    val rtl = Direction.rtl()
    var y = pad
    // (in loops, each place written only where it moved: closures over the sums and a boxed number for every child made
    // objects at every layout, a message's column at every token of an answer streaming in)
    i = 0
    while (i < children.size) {
      val child = children(i)
      Layout.place(child.position.left,
        if (center) pad + (inner - child.size.width()) / 2.0
        else if (rtl) pad + inner - child.size.width()
        else pad)
      Layout.place(child.position.top, y)
      // a child with no size takes no room and no gap: an optional line is left out of the column entirely
      if (Layout.shows(child) || (shared && child.flexShare > 0.0 && !child.roomless))
        y = y + child.size.height() + spacing
      i += 1
    }
  }
}
