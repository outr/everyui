package everyui.component

import everyui.Color
import everyui.component.types.{FontWeight, Semantics, TextDirection}
import everyui.font.MaterialIcon
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A small button that is on or off (`on`, both ways), named `name`, which is its tooltip too: a glyph, or a few
  * letters where they say it better ("Aa", ".*"). On, it wears the accent. A screen reader hears a toggle button and
  * whether it is pressed. A click, a tap, or Enter on it turns it over. */
class ToggleButton(on: Var[Boolean], name: String, glyph: MaterialIcon = MaterialIcon.Empty, letters: String = "")
  extends Container {
  // its square's side (`Theme.density`), read as it is made
  private val side: Double = Theme.density().of(ToggleButton.side)
  private val lit: Val[Boolean] = own(Val(focusShown() || event.pointer.over()))
  private val ink: Val[Color] = own(Val(if (on()) Theme.accent() else if (lit()) Theme.text() else Theme.muted()))
  private val mark: Component =
    if (letters.isEmpty) new MaterialIconView(glyph, Theme.density().of(20.0)) {
      color := ink()
      position.left @= Theme.density().of(6.0)
      position.top @= Theme.density().of(6.0)
    }
    else new TextView {
      content @= letters
      font.family @= Theme.monoFamily()
      font.size @= Theme.typeScale().size(Theme.typeScale().small, 13.0)
      font.weight @= FontWeight.Bold
      // the letters as they are written, ".*" never turned to "*." in a right-to-left language
      direction @= TextDirection.LeftToRight
      color := (if (on()) Theme.accentText() else ink())
      position.left := (side - size.width()) / 2.0
      position.top := (side - size.height()) / 2.0
    }

  focusable @= true
  radius @= Theme.shape().corner(Theme.shape().button, 8.0)
  tooltip @= name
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
    on @= !on()
  }

  override def kind: String = "ToggleButton(" + name + ")"
}

object ToggleButton {
  /** Its square's side. */
  val side: Double = 32.0
}
