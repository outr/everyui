package everyui.widget

/** What a widget of one cell shows (`WidgetSize.Cell`, 0.1.116): a round picture as large as the cell has room for, in
  * its middle, a short label under it where it fits, and the whole of it one press that opens the app at a path, as an
  * app's icon is.
  *
  * {{{
  *   content = request => persona(request.choices).map(p =>
  *     WidgetCell(request, WidgetPicture.Url(p.avatar), "/chat/new?persona=" + p.id, p.name))
  * }}} */
object WidgetCell {
  /** The least across a picture is for a label to be shown under it: where the label would leave less, the picture has the
    * room. */
  val leastPicture: Double = 36.0
  /** The most across a picture is, however large the widget. */
  val mostPicture: Double = 120.0
  /** Between the picture and the label. */
  val gap: Double = 4.0
  // how high the label's line is to its size, with a little to spare, as faces differ
  private val line: Double = 1.35

  /** `picture`, round, over `label` (one line, cut short with an ellipsis; "" for none), opening the app at `path`. A
    * label left out for want of room is what a screen reader says for the picture. */
  def apply(request: WidgetRequest, picture: WidgetPicture, path: String, label: String = "",
            colour: WidgetColour = WidgetColour.Text): WidgetNode = {
    val said = label.trim
    val shown = said.nonEmpty && labelled(request)
    val round = picture match {
      case already: WidgetPicture.Round => already
      case other => WidgetPicture.Round(other)
    }
    val face = middle(WidgetNode.Picture(round, across(request, shown), if (shown) "" else said))
    val parts = if (shown) Vector(face, middle(WidgetNode.Text(said, WidgetText.Caption, colour))) else Vector(face)
    WidgetNode.Column((WidgetNode.Spacer +: parts) :+ WidgetNode.Spacer, gap, Some(WidgetTap.Open(path)))
  }

  /** Whether a label fits under a picture in `request`'s room: not where the launcher has not said it. */
  def labelled(request: WidgetRequest): Boolean =
    request.width >= leastPicture && request.height - under(request) >= leastPicture

  /** How far across the picture is, over a label or alone. */
  def across(request: WidgetRequest, label: Boolean): Double =
    if (request.width <= 0.0 || request.height <= 0.0) leastPicture
    else {
      val high = if (label) request.height - under(request) else request.height
      math.max(1.0, math.min(mostPicture, math.min(request.width, high)))
    }

  // what the label and the gap over it take, at the person's text size
  private def under(request: WidgetRequest): Double =
    gap + WidgetText.points(WidgetText.Caption) * line * math.max(1.0, request.textScale)

  // in the middle of the column's width
  private def middle(node: WidgetNode): WidgetNode =
    WidgetNode.Row(Vector(WidgetNode.Spacer, node, WidgetNode.Spacer), gap = 0.0)
}
