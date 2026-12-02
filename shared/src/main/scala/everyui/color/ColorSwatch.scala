package everyui.color

import everyui.Color
import everyui.component.Container
import everyui.component.types.Semantics
import everyui.theme.{FocusLook, Theme}

/** A colour to choose with one press: a square `side` pixels across in `colour` (over checks if it is see-through),
  * ringed while it has the focus or is `chosen`. A click, a tap or OK calls `choose`. */
class ColorSwatch(val colour: Color, chosen: => Boolean, side: Double = Theme.density().of(ColorSwatch.side))(
  choose: Color => Unit) extends Container {
  // how far its colour is set in (`Theme.density`), read as it is made
  private val inset: Double = Theme.density().of(4.0)
  private val fill = new Container

  focusable @= true
  size.width @= side
  size.height @= side
  radius @= Theme.shape().of(6.0)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (focusShown() && !ringOut) FocusLook.widthOf(2.5) else if (chosen) 2.0 else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor :=
    (if (focusShown() && !ringOut) FocusLook.ringOf(Theme.accent()) else if (chosen) Theme.accent() else Theme.border())
  semantics @= Semantics.button(ColorText.hex(colour, alpha = true))
  tooltip @= ColorText.hex(colour, alpha = true)
  if (colour.alphaInt < 255) {
    val checks = new ColorChecker(side - inset * 2.0, side - inset * 2.0, 4.0)
    checks.position.left @= inset
    checks.position.top @= inset
    children += checks
  }
  fill.position.left @= inset
  fill.position.top @= inset
  fill.size.width @= side - inset * 2.0
  fill.size.height @= side - inset * 2.0
  fill.radius @= Theme.shape().of(3.0)
  fill.backgroundColor @= colour
  children += fill
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    choose(colour)
  }

  override def kind: String = "ColorSwatch(" + colour.toString + ")"
}

object ColorSwatch {
  val side: Double = 30.0
}
