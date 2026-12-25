package everyui.render

import everyui.spatial.Rect

/** A phone's whole window in the units of the render root, which lies inside its bars and is drawn `scale` times its size
  * (`Host.safeFrom`, `Host.scaleRoot`): what is drawn behind the bars is laid out over it (`Platform.windowBox`,
  * `NodeGroup.drawPast`). */
object WindowBox {
  /** The window, `wide` by `high` pixels, about a root `left` and `top` pixels in from its corner. A view is laid out on
    * whole units, so its size is rounded up: rounded to the nearest, it could fall a pixel short of the window's edge,
    * and a line of the ground show along it. */
  def of(left: Double, top: Double, wide: Double, high: Double, scale: Double): Rect =
    Rect(0.0 - left / scale, 0.0 - top / scale, math.ceil(wide / scale - 0.001), math.ceil(high / scale - 0.001))
}
