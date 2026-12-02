package everyui.chat

import everyui.font.MaterialIcon
import everyui.seam.Action

/** Something the app does to one message waiting in a [[Composer]]'s queue (`Composer.queuedActions`), from a button on
  * its chip before Edit and Remove: an icon, what it does (its tooltip, and what a screen reader says of it), and the
  * doing, which answers whether the message is done with and leaves the queue ("Send now", sent by the app: true) or
  * stays where it is (false). It is one of `Composer.draftActions`' (`toAction`). */
case class QueuedAction(icon: MaterialIcon, label: String, action: () => Boolean) {
  /** It as an `Action`, named by its words: `leave` takes the message off the queue where it answers true. */
  def toAction(leave: () => Unit): Action = Action(label, label, finished => {
    if (action()) leave()
    finished(true)
  }, icon)
}

object QueuedAction {
  /** `a` as an action on a queued message, which leaves it where it is. */
  def from(a: Action): QueuedAction = QueuedAction(a.icon, a.label, () => {
    a.perform()
    false
  })
}
