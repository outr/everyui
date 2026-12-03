package everyui.render

import everyui.qt.{Abi, Host, Ids}

/** Pinches (`everyui.zoom.ZoomCanvas`): a touchpad's pinch, which Qt hears as a native gesture (on Wayland). */
object Gestures {
  def pinches(): Boolean = true
  /** `node`'s gestures its own: a pinch told to `pinch` as it goes (how much larger since the last, and where, in the
    * app's units), and `ended` as it ends. */
  def take(node: RenderNode, pinch: (Double, Double, Double) => Unit, ended: () => Unit): Unit =
    Host.onNodeEvent(node.sg, Ids.Pinch, (factor, end, where) =>
      if (end != 0.0) ended()
      else {
        val at = where.split(' ').flatMap(_.toDoubleOption)
        if (at.length == 2) pinch(factor, Host.unscaled(at(0)), Host.unscaled(at(1)))
      })
  /** A finger's reach past a small control (`everyui.event.TapSlop`): none here, where Qt hears a mouse. */
  def slop(node: RenderNode, on: Boolean): Unit = ()
  /** `node` never the pointer's: a click and the wheel go through it, and all it holds, to what is under it. */
  def passThrough(node: RenderNode): Unit = Abi.eui_set_i32(node.sg, Ids.Pass, 1)
  /** `node` the pointer's only where one of its children is (a spotlight's dim round its hole). */
  def passBetween(node: RenderNode): Unit = Abi.eui_set_i32(node.sg, Ids.Pass, 2)
  /** Qt's own plain tips held back while EveryUI draws a tip (`everyui.tooltip.Tooltip`), the one showing hidden: a
    * component's rich tip is the only tip over it, whatever its children's or its neighbours' plain tips are. */
  def plainTips(held: Boolean): Unit = Abi.eui_plain_tips(if (held) 1 else 0)
}
