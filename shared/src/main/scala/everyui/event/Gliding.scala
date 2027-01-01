package everyui.event

import everyui.render.RenderNode

/** Which scrolls a finger's flick is still carrying on, for a platform that has to know: on an iPhone or an iPad a
  * finger put down anywhere in one stops it, and is no tap on what is under it, where the platform tells a touch to the
  * one thing it went down on (a row's button, which would have been pressed as the rows ran on). Said only where the
  * platform asks (`Stretch.on`); nothing listens elsewhere. */
object Gliding {
  /** Told as `node`'s content starts to glide and as it stops. The platform's, set as it starts. */
  private[everyui] var told: (RenderNode, Boolean) => Unit = (_: RenderNode, _: Boolean) => ()

  /** `flick` and `stretch`, both of the scroll `node`, told of as either starts and once neither goes on. */
  private[everyui] def follow(node: RenderNode, flick: Flick, stretch: Stretch): Unit = {
    val heard = (_: Boolean) => told(node, flick.gliding || stretch.springing)
    flick.heard = heard
    stretch.heard = heard
  }
}
