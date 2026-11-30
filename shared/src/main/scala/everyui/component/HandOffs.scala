package everyui.component

import everyui.focus.{FocusSuccessor, ReturnFocus}
import everyui.seam.Policy

/** A container's own focus hand-offs (`Container.focusSuccessor`, `Container.returnFocus`), made the first time either
  * is asked for, so a container never given one holds nothing for them. */
private[everyui] final class HandOffs(owner: Container) {
  val successor: Policy[FocusSuccessor] = owner.own(Policy.follow(Container.defaults.focusSuccessor))
  val back: Policy[ReturnFocus] = owner.own(Policy.follow(Container.defaults.returnFocus))
}
