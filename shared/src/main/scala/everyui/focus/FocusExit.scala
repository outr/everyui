package everyui.focus

import everyui.component.Component

/** What an arrow leaving a container does where nothing inside it lies that way (`FocusTravel`): goes `To` a
  * component (onto its focusable part nearest the focus), `Stop`s at the container's edge, or `Run`s an action in
  * place of moving. */
sealed trait FocusExit

object FocusExit {
  /** On to `target`: a header leading into a list, a panel handing back to a sidebar. */
  final case class To(target: Component) extends FocusExit
  /** Nowhere: the arrow stops at the edge (a dialog, a keyboard, a menu). */
  case object Stop extends FocusExit
  /** `action` run in place of moving, and the arrow goes no further. */
  final case class Run(action: () => Unit) extends FocusExit
}
