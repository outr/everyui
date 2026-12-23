package everyui.event

import everyui.render.Platform

/** A phone's touch felt under the finger. `tick` is a light one, for each value a control passes as a finger turns it
  * (`everyui.date.TimeWheel`): the platform's own (`Platform.hapticTick`: Android's clock tick, an iPhone's selection),
  * as the person's own settings have it, with no permission to ask for, and nothing anywhere else. An app may set
  * another in its place, or none (`Haptics.tick = () => ()`). */
object Haptics {
  var tick: () => Unit = () => Platform.hapticTick()
}
