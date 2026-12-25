package everyui.render

import android.view.ScaleGestureDetector

/** Pinches (`everyui.zoom.ZoomCanvas`): two fingers on the screen, recognised by the platform's own detector from the
  * touches the node hears. */
object Gestures {
  /** Whether a pinch can come: where there is a touch screen. */
  def pinches(): Boolean = Platform.touchSupport()

  /** `node`'s pinches told to `pinch` as they go (how much larger since the last, and the point between the fingers, in
    * the render root's coordinates), and `ended` as they finish. */
  def take(node: RenderNode, pinch: (Double, Double, Double) => Unit, ended: () => Unit): Unit = {
    val detector = new ScaleGestureDetector(Host.activity, new ScaleGestureDetector.SimpleOnScaleGestureListener {
      override def onScale(d: ScaleGestureDetector): Boolean = {
        val at = Array(0, 0)
        val root = Array(0, 0)
        node.view.getLocationOnScreen(at)
        Host.root.getLocationOnScreen(root)
        pinch(d.getScaleFactor.toDouble, (at(0) - root(0) + d.getFocusX) / Host.scale,
          (at(1) - root(1) + d.getFocusY) / Host.scale)
        true
      }
      override def onScaleEnd(d: ScaleGestureDetector): Unit = ended()
    })
    node.touchHook = Some(e => detector.onTouchEvent(e))
    node.listen()
  }

  /** `node` tapped by a finger from a little outside it where it is smaller than a fingertip (`everyui.event.TapSlop`),
    * or no longer (`TapReach`). Nothing on a television. */
  def slop(node: RenderNode, on: Boolean): Unit = TapReach.mark(node, on)

  /** `node` never the pointer's: a view that hears no touches lets them through to the views under it already. */
  def passThrough(node: RenderNode): Unit = ()

  /** `node` the pointer's only where one of its children is (a spotlight's dim round its hole): a view group that hears
    * no touches is already. */
  def passBetween(node: RenderNode): Unit = ()
  /** The platform's own plain tips held back while EveryUI draws a tip (`everyui.tooltip.Tooltip`): none to hold back
    * here. */
  def plainTips(held: Boolean): Unit = ()
}
