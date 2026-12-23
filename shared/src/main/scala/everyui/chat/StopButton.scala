package everyui.chat

import everyui.component.{Container, MaterialIconView}
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A [[Composer]]'s Stop, beside its Send while a reply is coming: a round outline with the stop glyph, quieter than
  * Send's filled circle, so the filled one is always Send. Out of use (`usable` false) it is muted, and a press does
  * nothing. Its label is read where it is said, so words of the language in use follow a change of it. */
class StopButton(label: => String, points: Double = Theme.density().of(36.0)) extends Container {
  /** Whether a press does anything. */
  val usable: Var[Boolean] = own(Var(true))
  /** A press, while it is usable. */
  val pressed: Channel[Unit] = Channel[Unit]

  private val lit: Val[Boolean] = own(Val(usable() && event.pointer.over()))
  private val glyph = new MaterialIconView(MaterialIcon.Stop, points * 0.55)

  focusable @= true
  size.width @= points
  size.height @= points
  radius @= points / 2.0
  // a glyph is its size square, so it is placed by its size rather than by what it measures
  glyph.position.left @= points * 0.225
  glyph.position.top @= points * 0.225
  glyph.color := (if (!usable()) Theme.muted() else Theme.text())
  backgroundColor := (if (focusShown()) FocusLook.groundOf(Theme.controlLit(), if (lit()) Theme.controlLit() else Theme.raised())
    else if (lit()) Theme.controlLit() else Theme.raised())
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its outline at rest
  if (FocusLook.offset)
    FocusLook.ringOutside(this, () => focusShown(), () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 1.5)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent())
    else if (usable()) Theme.muted() else Theme.border())
  tooltip := label
  semantics := Semantics.button(label)
  disabled := !usable()
  children += glyph
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    if (usable()) pressed @= (())
  }

  override def kind: String = "StopButton"
}
