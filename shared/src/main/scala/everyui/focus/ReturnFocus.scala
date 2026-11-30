package everyui.focus

import everyui.component.Component

/** Where the focus goes back to as something put up over the screen closes (a dialog, a menu, a picker: `Modal`):
  * `to` is asked with what had the focus before it went up (or what it was told to go back to: `Modal.returnTo`) and
  * says where the focus goes, which is then put back as the focus layer puts it back (`Focus.restore`: on what took
  * its place where it has left the screen; and, where a pointer is used, nowhere if nothing had it). A panel's own is
  * its `returnFocus`; every one follows `Container.defaults.returnFocus` until given one.
  * {{{
  *   dialog.returnFocus @= ReturnFocus(_ => Some(list))        // back on the list, whatever had it
  * }}} */
final case class ReturnFocus(to: Option[Component] => Option[Component])

object ReturnFocus {
  /** EveryUI's own: back where it was. */
  val before: ReturnFocus = ReturnFocus(was => was)
}
