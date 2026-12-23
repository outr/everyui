package everyui.chat

import everyui.Color
import everyui.component.{Container, MaterialIconView}
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** A [[Composer]]'s round button at the end of its line: Send, filled in the accent while there is something to send.
  * The composer never makes it Stop (its Stop is a [[StopButton]] of its own before it); `stopping` turns one an app
  * places itself into a Stop in the same look. Out of use (`usable` false) it is muted, and a press does nothing. Its labels are read where they are said, so words of
  * the language in use follow a change of it. */
class SendButton(sendLabel: => String, stopLabel: => String, points: Double = Theme.density().of(36.0))
  extends Container {
  /** Whether a press does anything. */
  val usable: Var[Boolean] = own(Var(false))
  /** Whether it stops rather than sends (never so in a [[Composer]]). */
  val stopping: Var[Boolean] = own(Var(false))
  /** A press, while it is usable. */
  val pressed: Channel[Unit] = Channel[Unit]

  private val lit: Val[Boolean] = own(Val(usable() && (focusShown() || event.pointer.over())))
  // its glyph for Send (`Icons.send`), read as it is made
  private val sendGlyph: MaterialIcon = Icons.send()
  private val glyph = new MaterialIconView(sendGlyph, points * 0.55)

  focusable @= true
  size.width @= points
  size.height @= points
  radius @= points / 2.0
  glyph.icon := (if (stopping()) MaterialIcon.Stop else sendGlyph)
  // a glyph is its size square, so it is placed by its size rather than by what it measures as it changes
  glyph.position.left @= points * 0.225
  glyph.position.top @= points * 0.225
  glyph.color := (if (!usable()) Theme.muted() else if (focusShown()) FocusLook.inkOf(Theme.background())
    else Theme.onAccent())
  backgroundColor := (if (!usable()) Theme.control()
    else if (focusShown()) FocusLook.groundOf(Theme.text(), if (lit()) Theme.accentLit() else Theme.accent())
    else if (lit()) Theme.accentLit() else Theme.accent())
  // (its focus is its fill: the look's ring is drawn as well only where the look gives one)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset)
    FocusLook.ringOutside(this, () => usable() && focusShown() && Theme.focusLook().ring.nonEmpty,
      () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth :=
    (if (usable() && focusShown() && Theme.focusLook().ring.nonEmpty && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => usable() && focusShown() && Theme.focusLook().ring.nonEmpty)
  borderColor := FocusLook.ringOf(Theme.accent())
  tooltip := (if (stopping()) stopLabel else sendLabel)
  semantics := Semantics.button(if (stopping()) stopLabel else sendLabel)
  disabled := !usable()
  children += glyph
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    if (usable()) pressed @= (())
  }

  override def kind: String = "SendButton"
}
