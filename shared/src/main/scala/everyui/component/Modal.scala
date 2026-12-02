package everyui.component

import everyui.focus.Focus
import everyui.theme.Theme
import everyui.Window
import reactify.*

/** youi's `Modal`: dialogs over everything, each on a sheet that dims what is under it. Showing one focuses the
  * component it names and keeps the focus inside it; a click on the sheet, Escape or Back closes it (before Back does
  * anything else), and the focus goes back to where it was.
  *
  * They stack. `over` puts one up ON TOP of the one up — a confirmation over a form, a date picker over the dialog its
  * field is in, a word that something is under way over the dialog that started it — and closing that one is back to
  * the one under it, whole, with the focus on what opened it; `show` puts one up IN PLACE of the one on top, for a
  * screen's dialog that means to leave the one before. EveryUI's own (`DialogPanel`, `Dialogs`, the pickers, the
  * menus) go over. Only the top one is live: Back, Escape and a click on the sheet close it alone, the focus is kept
  * in it, and whatever reads the screen hears only it (what is under its sheet is `readerHidden`). One put up while
  * another is on top and in view is that one's: closing that one, however, closes it first. A dialog that is not
  * `dismissible` ignores Back and the sheet (something is being written, and leaving now would act on a screen that
  * is about to change); only the code that put it up takes it down, by `remove`.
  *
  * A dialog is made for its showing: once it has closed, the sheet it was on and the panel are taken apart
  * (Component.dispose), a turn later. Left whole, each stayed bound to what lives on (the size of the screen, the
  * theme), which held it and all it held for as long as the app ran: on a Roku, every dialog ever closed, its words and
  * its words and its rounded corners. A panel put up to be shown again is put up with `keep`, and is left whole.
  *
  * Each window has its own stack (`ModalStack`): what is here is the window acting's (`Window.current`), a dialog put
  * up in it dims and holds that window alone, and the others go on as they were. */
object Modal {
  private def here: ModalStack = Window.current.modals

  /** How many dialogs have been put up so far in the window acting: a right click that put one up (a `Menu`) was
    * answered by the app. */
  def opened: Int = here.opened

  /** Whether something covering the WHOLE of the window acting on its own account is over the top of it — a
    * screensaver (`ModalStack.covered`). */
  def covered: Var[Boolean] = here.covered

  /** Whether a dialog is up at all in the window acting, covered or not. */
  def showing: Boolean = here.showing

  /** The panel of the dialog on top in the window acting, if one is up. */
  def top: Option[Container] = here.top

  /** Whether a dialog is up in the window acting where it can be seen, and so holds the focus and Back. */
  def inView: Boolean = here.inView

  /** Whether `c` is in a dialog waiting under a cover, in its window: not to be focused. */
  def hides(c: Component): Boolean = c.window.modals.hides(c)

  /** Put `panel` up in the window acting, in place of the dialog on top there (`ModalStack.show`). */
  def show(panel: Container, focus: Component, after: () => Unit = () => (), dismissible: Boolean = true,
           dim: Boolean = true, centre: Boolean = true, keep: Boolean = false): Unit =
    here.show(panel, focus, after, dismissible, dim, centre, keep)

  /** Put `panel` up in the window acting, on top of whatever dialog is up there (`ModalStack.over`). */
  def over(panel: Container, focus: Component, after: () => Unit = () => (), dismissible: Boolean = true,
           dim: Boolean = true, centre: Boolean = true, keep: Boolean = false): Unit =
    here.over(panel, focus, after, dismissible, dim, centre, keep)

  /** The shortcuts of the dialog that is `panel`, while it is up, in whichever window it is up: in force over the
    * screen's and the global ones (a layer, `Keymap.layers`) while it is the dialog on top there and not covered, made
    * the first time they are asked for. A dialog's own Ctrl+Enter, a picker's option chords:
    * {{{
    *   Modal.over(panel, field)
    *   Modal.keymap(panel).foreach(_.add("form.send", "Send", Chord("Enter", primary = true))(send()))
    * }}} */
  def keymap(panel: Container): Option[everyui.keymap.Keymap] = holding(panel).keymap(panel)

  /** Take down the dialog on top in the window acting: the one a button in it closes. */
  def close(): Unit = here.close()

  /** Take down the dialog that is `panel`, in whichever window it is up (`ModalStack.remove`). */
  def remove(panel: Container): Unit = holding(panel).remove(panel)

  /** Where the focus goes back to when the dialog that is `panel` closes (`ModalStack.returnTo`). */
  def returnTo(panel: Container, to: Option[Component]): Unit = holding(panel).returnTo(panel, to)

  /** What the window acting's edges outside the app's screen are painted now (`#rrggbb`), "" the theme's background. */
  private[everyui] def edgesPainted: String = here.edgesPainted

  // the stack `panel` is up in: its window's, else the window acting's
  private def holding(panel: Container): ModalStack = {
    var found: ModalStack = null
    Window.all.foreach(w => if (found == null && w.rooted && w.modals.holds(panel)) found = w.modals)
    if (found == null) here else found
  }
}
