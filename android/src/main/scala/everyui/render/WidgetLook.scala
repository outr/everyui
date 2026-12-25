package everyui.render

import everyui.widget.WidgetSize

/** One of the looks a placed widget is drawn in, each asked of its kind by itself: its size class, and for a cell
  * whether it is wider than high, as on a phone on its side. A cell has so little room that one look for both would have
  * the least of each, and no label under its picture either way. */
private[render] case class WidgetLook(size: WidgetSize, wide: Boolean = false) {
  /** What it is kept under, beside the widget's id. */
  def name: String = size.toString + (if (wide) "-wide" else "")
}

private[render] object WidgetLook {
  /** The look of a widget of `size` in `width` by `height` points. */
  def of(size: WidgetSize, width: Double, height: Double): WidgetLook =
    WidgetLook(size, size == WidgetSize.Cell && width > height)
}
