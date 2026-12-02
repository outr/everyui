package everyui.chat

import everyui.font.MaterialIcon
import everyui.seam.Action

/** Something an app does from a [[Composer]]'s paused queue (`Composer.queueActions`): what it says, what it does,
  * and an icon before its words. It shows after the composer's own (Resume, Send next, Clear queue), or in their ⋮
  * where the line has no room for it. It is one of `Composer.pausedActions`' (`toAction`). */
case class QueueAction(label: String, action: () => Unit, icon: Option[MaterialIcon] = None) {
  /** It as an `Action`, named by its words. */
  def toAction: Action = Action.now(label, label, icon.getOrElse(MaterialIcon.Empty))(action)
}

object QueueAction {
  /** `a` as one of a paused queue's actions. */
  def from(a: Action): QueueAction =
    QueueAction(a.label, () => a.perform(), if (a.icon == MaterialIcon.Empty) None else Some(a.icon))
}
