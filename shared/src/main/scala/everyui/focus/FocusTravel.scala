package everyui.focus

import everyui.component.{Component, Container}
import everyui.event.Key

/** Where an arrow goes as it leaves a container, nothing inside it lying that way: `exit` is asked with the container,
  * the arrow and what has the focus, as the arrow comes (so an exit that depends on what shows is worked out then,
  * rather than set again by hand as it changes), and says what it does (`FocusExit`); None leaves it to the container
  * it is in. A container's own is its `focusTravel`; every container follows `Container.defaults.focusTravel` until
  * given one, which is `stated`: what the container said with `exitFocus`, `stopFocus` and `exitAction`.
  * {{{
  *   header.focusTravel @= FocusTravel((box, way, from) =>
  *     if (way == Key.ArrowDown) Some(FocusExit.To(if (results().isEmpty) empty else list)) else FocusTravel.stated.exit(box, way, from))
  * }}} */
final case class FocusTravel(exit: (Container, Key, Component) => Option[FocusExit])

object FocusTravel {
  /** EveryUI's own: what the container stated (`Container.exitFocus`, `stopFocus`, `exitAction`), an action before an
    * exit; None where it stated nothing that way. */
  val stated: FocusTravel = FocusTravel((box, way, _) => box.statedExit(way))
}
