package everyui.component

/** A dialog with a default button, which Return presses (`Dialog`, `everyui.dialog.DialogPanel`): while it is the
  * dialog on top, Return with the focus in it on nothing a press would reach itself (nothing at all, as a pointer
  * leaves it on the web; the dialog; words that only scroll) or on the default button presses the default button.
  * Return on another of its buttons presses that one, as OK on a remote does, and a control or a field that takes
  * Return itself (a box of lines, a field being typed in, a box ticked) keeps it. Escape and Back are its cancel. */
trait DialogDefault {
  /** What Return does with the focus on `focused` (None: on nothing): the default button pressed, or None to leave
    * Return to what has the focus. */
  def returnPress(focused: Option[Component]): Option[() => Unit]
}

object DialogDefault {
  /** Whether Return, the focus on `focused` in `panel`, is the default button's (`default`): the focus on nothing,
    * on the panel, on what only scrolls, or on the default button itself. */
  def idle(focused: Option[Component], panel: Component, default: Component): Boolean = focused match {
    case None => true
    case Some(c) => (c eq panel) || (c eq default) || c.isInstanceOf[ScrollContainer]
  }
}
