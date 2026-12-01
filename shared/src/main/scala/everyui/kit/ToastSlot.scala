package everyui.kit

import everyui.component.{Component, Container}
import reactify.*

/** One window's toast (`Window.toasts`): the one showing there, how many it has shown, and what its toasts keep clear
  * of. Each window shows its own, as `Toast` puts them up in the window acting. */
final class ToastSlot private[everyui] () {
  private[kit] var showing: Option[Container] = None
  private[kit] var made: Int = 0
  // what toasts keep clear of, while each is on the screen
  private[kit] val clear: Var[List[Component]] = Var(Nil)
}
