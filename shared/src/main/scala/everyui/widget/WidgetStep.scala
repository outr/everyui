package everyui.widget

/** How a part of a column with a least height (`WidgetNode.Heightened`) is drawn in whole pixels: `least` pixels high at
  * least (0 for a part with none), its top `off` pixels short of where it would be were pixels not whole (past it where
  * under 0). Each such part takes up what those above it lost to rounding, so that a line lies within a pixel of where
  * its dp say however many are above it, rather than half a pixel further off with each. */
final case class WidgetStep(least: Int = 0, off: Double = 0.0)

object WidgetStep {
  /** How high a divider (`WidgetNode.Divider`) is. */
  val divider: Double = 1.0

  /** The least height of `node` in dp, the most of those around it: 0 where it has none. */
  def tall(node: WidgetNode): Double = node match {
    case WidgetNode.Heightened(least, inner) => math.max(WidgetNode.height(least), tall(inner))
    case WidgetNode.Scaled(_, inner) => tall(inner)
    case WidgetNode.Shadowed(inner) => tall(inner)
    case WidgetNode.Animated(_, inner) => tall(inner)
    case _ => 0.0
  }

  /** The gap drawn for `points`: 4, 8, 12 or 16, none under 2. */
  def gap(points: Double): Double =
    if (points < 2.0) 0.0 else List(4.0, 8.0, 12.0, 16.0).minBy(g => math.abs(g - points))

  /** Whether part `i` has the gap of its row or column before it: none beside the room left, which is room already. */
  def apart(parts: Vector[WidgetNode], i: Int): Boolean =
    i > 0 && WidgetNode.bare(parts(i)) != WidgetNode.Spacer && WidgetNode.bare(parts(i - 1)) != WidgetNode.Spacer

  /** Each part of a column, `points` apart, on a screen of `density` pixels a dp, the column's own top `off` short. Below
    * a part whose height is its words' the reckoning begins again. */
  def of(parts: Vector[WidgetNode], points: Double, density: Double, off: Double = 0.0): Vector[WidgetStep] =
    walk(parts, points, density, off)._1

  private def walk(parts: Vector[WidgetNode], points: Double, density: Double,
                   off: Double): (Vector[WidgetStep], Double) = {
    var now = off
    val steps = parts.indices.toVector.map { i =>
      if (apart(parts, i)) now += lost(gap(points), density)
      val high = tall(parts(i)) * density
      val step = WidgetStep(if (high <= 0.0) 0 else math.max(1, math.round(now + high).toInt), now)
      now = if (high <= 0.0) after(parts(i), density, now) else now + high - step.least
      step
    }
    (steps, now)
  }

  // how short of its place what follows `node` is, a part with no least height
  private def after(node: WidgetNode, density: Double, off: Double): Double = node match {
    case WidgetNode.Divider => off + lost(divider, density)
    case WidgetNode.Column(parts, points, None, None) => walk(parts, points, density, off)._2
    case WidgetNode.Scaled(_, inner) => after(inner, density, off)
    case WidgetNode.Shadowed(inner) => after(inner, density, off)
    case WidgetNode.Animated(_, inner) => after(inner, density, off)
    case _ => 0.0
  }

  // what a height that a layout says in dp loses as Android rounds it, a pixel at least
  private def lost(dp: Double, density: Double): Double =
    if (dp <= 0.0) 0.0 else dp * density - math.max(1L, math.round(dp * density)).toDouble
}
