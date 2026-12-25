package everyui.map

import everyui.component.ImageView
import everyui.spatial.Rect

/** One tile a map has asked for: where its picture is, whether that has been asked for yet and is on its way or here
  * (`started`), and has come (`view`, the picture to draw) or failed at its latest try; the last of the map's passes
  * that wanted or drew it (`used`), which the cache lets go of the oldest by; and where it was last placed. */
private[map] class TileEntry(val tile: MapTile, val address: String) {
  var started: Boolean = false
  var view: Option[ImageView] = None
  var failed: Boolean = false
  var used: Int = 0
  var placed: Option[Rect] = None
  /** The tries in a row that failed since its waits last started over, those the platform said were sure (there is no
    * such tile), and whether it is asked for no more for it. */
  var failures: Int = 0
  var sure: Int = 0
  var givenUp: Boolean = false
  /** Whether its wait is over, so that it is asked for again as soon as it is wanted; and which wait counts: one since
    * called off does nothing. */
  var owed: Boolean = false
  var timer: Int = 0

  def loaded: Boolean = view.nonEmpty
  /** Whether it has come, one way or the other. */
  def done: Boolean = view.nonEmpty || failed
}
