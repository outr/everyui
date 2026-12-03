package everyui.component

import everyui.focus.{FocusSuccessor, FocusTravel, ReturnFocus}
import everyui.seam.Policy

/** A container's own focus hand-offs (`Container.focusSuccessor`, `Container.returnFocus`, `Container.focusTravel`),
  * made the first time one is asked for, so a container never given one holds nothing for them. */
private[everyui] final class HandOffs(owner: Container) {
  val successor: Policy[FocusSuccessor] = owner.own(Policy.follow(Container.defaults.focusSuccessor))
  val back: Policy[ReturnFocus] = owner.own(Policy.follow(Container.defaults.returnFocus))
  // its arrows' travel, made the first time it is asked for
  private var travelOwn: Policy[FocusTravel] = null

  /** Its arrows' travel, made now where it was not. */
  def travel: Policy[FocusTravel] = {
    if (travelOwn == null) travelOwn = owner.own(Policy.follow(Container.defaults.focusTravel))
    travelOwn
  }

  /** Whether it was given a travel of its own. */
  def travelMade: Boolean = travelOwn != null

  /** Its arrows' travel as it stands: its own where it was made, else the app's. */
  def travelled: FocusTravel = if (travelOwn == null) Container.defaults.focusTravel() else travelOwn()
}
