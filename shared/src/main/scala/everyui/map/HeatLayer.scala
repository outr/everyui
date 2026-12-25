package everyui.map

import everyui.PlatformKind
import everyui.draw.{Drawing, Figure, Path}
import everyui.render.Platform
import everyui.spatial.Rect

/** A map's heat (`MapView.heat`), drawn as one drawing under its shapes: the field worked out on a coarse grid over the
  * view and some way round it (`HeatField`) and outlined at a score of levels, each filled over the last. It is worked
  * out again only as a pan leaves what it covers and at each quarter of a zoom; between them it is moved with the tiles
  * and drawn a little larger or smaller.
  *
  * Where only rectangles are drawn (a Roku, an iPhone, an iPad and an Apple TV: `everyui.draw.Block`), it is squares of
  * a coarser grid, those side by side of the same warmth as one. */
private[map] class HeatLayer(map: MapView) {
  val drawing: Drawing = new Drawing

  // the points in the world, x, y and weight each; what they were made of; and the field drawn now, None for none
  private var points: Array[Double] = new Array[Double](0)
  private var drawnOf: Option[MapHeat] = None
  private var covered: Option[MapFrame] = None
  // the most weight within a radius, for the scale it was found at
  private var most: Option[(Double, Double)] = None

  drawing.visible @= false

  /** How many times a field has been worked out, for a look (the specs). */
  var worked: Int = 0

  def set(heat: Option[MapHeat]): Unit = {
    drawnOf = heat
    covered = None
    most = None
    val warm = heat.map(_.points.filter(_.weight > 0.0)).getOrElse(Vector.empty)
    points = new Array[Double](warm.length * 3)
    var i = 0
    warm.foreach { p =>
      points(i) = WebMercator.x(p.at.lng)
      points(i + 1) = WebMercator.y(p.at.lat)
      points(i + 2) = p.weight
      i += 3
    }
  }

  /** Drawn on `frame` for `sight` (the world's box in view) at `zoom`. */
  def update(frame: MapFrame, sight: Rect, zoom: Double): Unit = drawnOf match {
    case Some(heat) if heat.shows(zoom) && points.nonEmpty && heat.radius > 0.0 =>
      val scale = WebMercator.scaleOf(math.floor(zoom * 4.0 + 0.5) / 4.0)
      val f = covered match {
        case Some(f) if f.scale == scale && f.world.contains(sight.x, sight.y) &&
          f.world.contains(sight.right, sight.bottom) => f
        case _ =>
          val w = sight.width * scale
          val h = sight.height * scale
          val spare = math.max(w, h) / (if (HeatLayer.squares) 8.0 else 4.0)
          val fresh = MapFrame(sight.x - spare / scale, sight.y - spare / scale, scale, w + spare * 2.0, h + spare * 2.0)
          covered = Some(fresh)
          work(heat, fresh)
          fresh
      }
      // drawn larger or smaller about its middle, as every platform scales, and so moved to where its corner belongs
      val k = frame.scale / f.scale
      drawing.scale @= k
      drawing.position.left @= frame.left(f.x) - (1.0 - k) * f.width / 2.0
      drawing.position.top @= frame.top(f.y) - (1.0 - k) * f.height / 2.0
      drawing.visible @= true
    case _ => drawing.visible @= false
  }

  private def work(heat: MapHeat, f: MapFrame): Unit = {
    worked += 1
    drawing.size.width @= f.width
    drawing.size.height @= f.height
    val full = heat.full.filter(_ > 0.0).getOrElse(densest(heat.radius, f.scale))
    val step = if (HeatLayer.squares) math.max(16.0, math.floor(heat.radius * 0.75)) else math.max(3.0, heat.radius / 4.0)
    val field = HeatField.over(f.width, f.height, step)
    var i = 0
    while (i < points.length) {
      val x = f.left(points(i))
      val y = f.top(points(i + 1))
      if (x > -heat.radius && y > -heat.radius && x < f.width + heat.radius && y < f.height + heat.radius)
        field.add(x, y, points(i + 2), heat.radius)
      i += 3
    }
    // (squares that lie side by side are each see-through themselves; outlines filled one over another are not, but for
    // the soft edge, and the whole of them is)
    drawing.opacity @= (if (HeatLayer.squares) 1.0 else math.max(0.0, math.min(1.0, heat.opacity)))
    drawing.figures @= (if (HeatLayer.squares) HeatLayer.blocks(field, heat, full) else HeatLayer.bands(field, heat, full))
  }

  // the most weight in any square of the world a radius across, at `scale`
  private def densest(radius: Double, scale: Double): Double = most match {
    case Some((at, weight)) if at == scale => weight
    case _ =>
      val side = radius / scale
      var squares: Map[String, Double] = Map.empty
      var found = 0.0
      var i = 0
      while (i < points.length) {
        val key = math.floor(points(i) / side).toLong.toString + ":" + math.floor(points(i + 1) / side).toLong.toString
        val now = squares.getOrElse(key, 0.0) + points(i + 2)
        squares = squares + (key -> now)
        if (now > found) found = now
        i += 3
      }
      most = Some((scale, found))
      found
  }
}

private[map] object HeatLayer {
  /** How many levels the field is outlined at, and how many shades its squares have. */
  private val levels = 16
  private val shades = 6

  /** Whether the platform draws only rectangles. */
  def squares: Boolean = Platform.kind == PlatformKind.Roku || Platform.kind == PlatformKind.TvOS ||
    Platform.kind == PlatformKind.IOS

  /** How solid level `k` of `n` (from 1) is: the first quarter of them fade in, a soft edge. */
  private def solid(k: Int, n: Int): Double = math.min(1.0, k * 4.0 / n)

  /** The field as an outline at each level, the warmer filled over the cooler. */
  def bands(field: HeatField, heat: MapHeat, full: Double): List[Figure] =
    if (!field.ready(full * 0.5 / levels)) Nil
    else {
      var out: List[Figure] = Nil
      var k = 1
      while (k <= levels) {
        val path = field.outline(full * (k - 0.5) / levels)
        if (!path.isEmpty) {
          // what is under it shows through until the two together are as solid as this level is to be
          val under = solid(k - 1, levels)
          val alpha = if (under >= 1.0) 1.0 else (solid(k, levels) - under) / (1.0 - under)
          out = Figure(path, fill = Some(heat.colourAt((k - 1.0) / (levels - 1.0)).withAlpha(alpha))) :: out
        }
        k += 1
      }
      out.reverse
    }

  /** The field as squares about the grid's crossings, a run of the same shade along a row as one rectangle. */
  def blocks(field: HeatField, heat: MapHeat, full: Double): List[Figure] = {
    var out: List[Figure] = Nil
    var j = 1
    while (j < field.down - 1) {
      var i = 1
      while (i < field.across - 1) {
        val s = shade(field.at(i, j), full)
        var end = i + 1
        while (end < field.across - 1 && shade(field.at(end, j), full) == s) end += 1
        if (s > 0) out = Figure(Path.rect((i - 1.5) * field.step, (j - 1.5) * field.step, (end - i) * field.step,
          field.step), fill = Some(heat.colourAt((s - 1.0) / (shades - 1.0)).withAlpha(solid(s, shades) *
          math.max(0.0, math.min(1.0, heat.opacity))))) :: out
        i = end
      }
      j += 1
    }
    out.reverse
  }

  // which of the shades (from 1; 0 for none) `value` is drawn in
  private def shade(value: Double, full: Double): Int =
    math.max(0, math.min(shades, math.floor(value / full * shades + 0.5).toInt))
}
