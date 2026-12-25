package everyui.map

import everyui.Color

/** Where on a map there is much of something (`MapView.heat`): `points`, each with a weight, drawn as one smooth
  * translucent field over the tiles and under the shapes and the markers, in `colours` from the least to the most.
  *
  * Each point warms the ground `radius` pixels of the screen round it, less the further off, the same at every zoom, so
  * points that run together from afar come apart as the map comes closer. `full` is how much weight in one place is
  * drawn in the last of the colours; None takes the most there is within a radius anywhere on the map at the zoom shown,
  * so a pan changes no colour, and a zoom may: give it for colours that mean the same number throughout. `opacity` is the
  * whole field's, over the tiles. It is drawn between the zooms `from` and `until`.
  *
  * It is for the eye alone: no pointer finds it, and a screen reader is told nothing of it, so an app says what it
  * shows in words too (the map's `label`, a list beside it).
  *
  * {{{
  *   map.heat @= Some(MapHeat(calls.map(c => HeatPoint(c.at, c.count))))
  *   map.heat @= Some(MapHeat(points, radius = 40.0, full = Some(25.0), until = Some(14.0)))
  * }}} */
case class MapHeat(points: Vector[HeatPoint], radius: Double = 28.0, full: Option[Double] = None,
                   colours: Vector[Color] = MapHeat.warm, opacity: Double = 0.65, from: Double = 0.0,
                   until: Option[Double] = None) {
  /** Whether it is drawn at `zoom`. */
  def shows(zoom: Double): Boolean = zoom >= from && until.forall(zoom < _)

  /** The colour `t` of the way from the least (0) to the most (1). */
  def colourAt(t: Double): Color =
    if (colours.isEmpty) Color.Clear
    else {
      val along = math.max(0.0, math.min(1.0, t)) * (colours.length - 1)
      val i = math.min(colours.length - 1, math.floor(along).toInt)
      if (i + 1 >= colours.length) colours(i) else colours(i).blend(colours(i + 1), along - i)
    }
}

object MapHeat {
  /** Pale yellow through orange to a dark red: each darker than the one before, so the order reads without telling the
    * colours apart. */
  lazy val warm: Vector[Color] = Vector("FFE082", "FFB300", "F4511E", "C62828", "7F0000").map(h => Color.fromHex(h))
}
