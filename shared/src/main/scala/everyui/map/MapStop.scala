package everyui.map

import everyui.spatial.Rect

/** Something on a map the keys can come to (`MapCursor`): the `feature` there, the `box` of the world it takes (a
  * marker's or a cluster's is a point), the app's `keys` in it (a cluster's markers', or its own), the zooms it is drawn
  * between, and the marker layer's `spot` for it, "" for a shape. */
private[map] class MapStop(val feature: MapFeature, val box: Rect, val keys: Vector[String], val from: Double,
                           val until: Option[Double], val spot: String) {
  /** Whether it is the marker or the shape the app calls `key`, or a cluster holding that marker; a marker and a shape
    * may share a key, and are told apart by `shape`. */
  def holds(key: String, shape: Boolean): Boolean = isShape == shape && keys.contains(key)

  def isShape: Boolean = spot.isEmpty
}
