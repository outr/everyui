package everyui.focus

import everyui.component.{Component, Container}

/** Where the focus goes in a container when what had it has left the screen (a list built over, a rail read again):
  * `pick` is asked with the container and what left, a turn after it left, once what takes its place is there, and
  * says what takes the focus; None leaves it to EveryUI's own way, as `nearest` always does (the part now where it
  * was, else the next, else the one before, else the container's entry: `Focus.successor`). A container's own is its
  * `focusSuccessor`; every container follows `Container.defaults.focusSuccessor` until given one.
  * {{{
  *   rail.focusSuccessor @= FocusSuccessor.first                                     // the first card
  *   rail.focusSuccessor @= FocusSuccessor((box, gone) => cards.find(_.key == keyOf(gone)))   // the same card again
  * }}} */
final case class FocusSuccessor(pick: (Container, Component) => Option[Component])

object FocusSuccessor {
  /** EveryUI's own: what took its place, by where it was (`Focus.successor`). */
  val nearest: FocusSuccessor = FocusSuccessor((_, _) => None)
  /** The container's entry, else its first that takes the focus. */
  val first: FocusSuccessor = FocusSuccessor((box, _) => Focus.entryOf(box))
}
