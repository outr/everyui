package everyui.map

/** A place that is warm (`MapHeat`), and by how much: `weight` is how many of whatever is counted are there. One of no
  * weight, or less, is left out. */
case class HeatPoint(at: LatLng, weight: Double = 1.0)
