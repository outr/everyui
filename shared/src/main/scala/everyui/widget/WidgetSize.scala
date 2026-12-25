package everyui.widget

/** A widget's size class, from the size the launcher gives it: a cell (one cell of the home screen, as an app's icon
  * has, 0.1.116: `WidgetCell`), compact (a cell or two square: an unread count, the next event), medium (wide and
  * short: a few rows) and large (a list). A kind may give one layout for several. */
enum WidgetSize {
  // smallest first, which `within` goes by
  case Cell, Compact, Medium, Large
}

object WidgetSize {
  /** A widget narrower than this one way and under `cellWithin` the other is a cell: launchers' cells run from about 57
    * by 102 points upright to 127 by 51 on its side. */
  val cellBelow: Double = 110.0
  val cellWithin: Double = 130.0
  /** Under this many points wide, a widget is compact. */
  val compactBelow: Double = 200.0
  /** Under this many points tall, a widget wider than a compact one is medium; at it or over, large. */
  val mediumBelow: Double = 200.0

  /** The size class of a widget `width` by `height` points; compact where the launcher has not said (0). */
  def of(width: Double, height: Double): WidgetSize =
    if (width > 0.0 && height > 0.0 && math.min(width, height) < cellBelow && math.max(width, height) < cellWithin) Cell
    else if (width < compactBelow) Compact
    else if (height < mediumBelow) Medium
    else Large

  /** `size` as a kind that draws only `sizes` has it: the largest of them not larger, or the smallest of them where
    * every one is larger. A kind with no sizes draws every size but a cell, which a kind lists to have. */
  def within(size: WidgetSize, sizes: Set[WidgetSize]): WidgetSize =
    if (sizes.isEmpty) { if (size == Cell) Compact else size }
    else if (sizes.contains(size)) size
    else {
      val under = sizes.filter(_.ordinal < size.ordinal)
      if (under.nonEmpty) under.maxBy(_.ordinal) else sizes.minBy(_.ordinal)
    }
}
