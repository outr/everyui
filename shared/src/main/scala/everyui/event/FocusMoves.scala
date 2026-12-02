package everyui.event

import everyui.component.Component
import everyui.render.Platform

/** When the focus last moved, by `Platform.ticks()`, and what had it before: what a click on a container asks before it
  * takes the focus, since a field inside it takes the focus as the press goes down, before the click that press ends
  * in arrives; and what a menu dropped from a button goes back to, where the press on the button took the focus from
  * a field. */
object FocusMoves {
  /** How long before a click a focus that moved counts as that click's own press having moved it, in milliseconds. */
  val press: Double = 1000.0
  private var at: Double = -1.0e9
  private var watching: Boolean = false
  private var now: Option[Component] = None
  // what had the focus before it last moved, where that is on the screen still: told only within a press's length
  // (`before`), kept until the focus moves again or it leaves the screen (`offScreen`). No timer lets go of it: one a
  // press after every move of the focus woke an app left alone a second later.
  private var was: Option[Component] = None

  /** Follow the focus from now on (once): the first click channel made asks for it. */
  def watch(): Unit = if (!watching) {
    watching = true
    now = everyui.focus.Focus.focused()
    everyui.focus.Focus.focused.attach { f =>
      // (what left the screen with it, or before, is not kept: nothing is coming back to it)
      was = now.filter(onScreen)
      now = f
      at = Platform.ticks()
    }
  }

  /** Something was taken off the screen (`Focus.offScreen`): what had the focus before is let go of where it went. */
  def offScreen(): Unit = if (was.exists(c => !onScreen(c))) was = None

  /** Whether the focus moved just now: within a press's length of this moment. */
  def justMoved: Boolean = Platform.ticks() - at < press

  /** What had the focus before it moved, where it moved just now; else None. */
  def before: Option[Component] = if (justMoved) was else None

  // whether `c` is in a window: its topmost container a window's root
  private def onScreen(c: Component): Boolean = {
    var top = c
    while (top.parent().nonEmpty) top = top.parent().get
    top match {
      case _: everyui.WindowRoot => true
      case _ => false
    }
  }
}
