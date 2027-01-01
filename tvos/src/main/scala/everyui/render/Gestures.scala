package everyui.render

import everyui.event.TapSlop
import everyui.tvos.*

/** Pinches (`everyui.zoom.ZoomCanvas`): the Siri Remote's touch surface reaches the app as its arrows, so no pinch ever
  * comes; a canvas zooms by its keys here. */
object Gestures {
  def pinches(): Boolean = false

  def take(node: RenderNode, pinch: (Double, Double, Double) => Unit, ended: () => Unit): Unit = ()

  /** `node` tapped by a finger from a little outside it where it is smaller than a fingertip (`everyui.event.TapSlop`),
    * on an iPhone or an iPad (`uiTouch`); an Apple TV has no finger on the screen. */
  def slop(node: RenderNode, on: Boolean): Unit = if (!Platform.tv()) {
    if (!ruled) {
      ruled = true
      uiOnTapReach((x: Double, y: Double, left: Double, top: Double, width: Double, height: Double) =>
        TapSlop.distance(x, y, left, top, width, height))
    }
    uiSetTapReach(node.sg, on)
  }
  // whether the runtime has been told how near is near enough
  private var ruled = false

  /** No pointer to let through. */
  def passThrough(node: RenderNode): Unit = ()
  def passBetween(node: RenderNode): Unit = ()
  /** The platform's own plain tips held back while EveryUI draws a tip (`everyui.tooltip.Tooltip`): an iPad's pointer's
    * (`RenderNode.setTooltip`). */
  def plainTips(held: Boolean): Unit = if (!Platform.tv()) uiPlainTips(held)
}
