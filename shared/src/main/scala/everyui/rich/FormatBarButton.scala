package everyui.rich

import everyui.Color
import everyui.component.{Container, MaterialIconView, ToggleButton}
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One of a [[FormatBar]]'s buttons: a glyph named `name` (its tooltip, and what a screen reader hears, with whether it
  * is on), lit in the accent while its format is on across what is chosen (`isOn`), and `press` run by a click, a tap
  * or Enter. A click takes no focus, so the editor keeps what is chosen in it. */
class FormatBarButton(val glyph: MaterialIcon, name: => String, isOn: => Boolean, press: () => Unit) extends Container {
  /** Whether its format is on across all that is chosen, or where the caret is. */
  val on: Val[Boolean] = own(Val(isOn))
  // its square's side (`Theme.density`), read as it is made
  private val side: Double = Theme.density().of(ToggleButton.side)
  private val lit: Val[Boolean] = own(Val(focusShown() || event.pointer.over()))
  private val mark = new MaterialIconView(glyph, Theme.density().of(20.0)) {
    color := (if (on()) Theme.accent() else if (lit()) Theme.text() else Theme.muted())
    position.left @= Theme.density().of(6.0)
    position.top @= Theme.density().of(6.0)
  }

  focusable @= true
  radius @= Theme.shape().corner(Theme.shape().button, 8.0)
  tooltip := name
  size.width @= side
  size.height @= side
  backgroundColor := (if (on()) Theme.accent().withAlpha(0.2)
    else if (focusShown()) FocusLook.fillOf(Theme.controlLit())
    else if (lit()) Theme.controlLit() else Color.Clear)
  semantics := Semantics.toggle(name, on())
  tapSlop @= true
  children += mark
  event.click.attach { e =>
    e.consume()
    press()
  }

  /** Runs it, as a click does: for an app's own key or a spec. */
  def activate(): Unit = press()

  /** What it is named: its tooltip. */
  def label: String = name

  override def kind: String = "FormatBarButton(" + name + ")"
}
