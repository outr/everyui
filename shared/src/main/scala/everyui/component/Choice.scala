package everyui.component

import everyui.theme.{FocusLook, Theme}
import everyui.component.types.Semantics
import reactify.*

/** One of a set of choices: the chosen one wears the accent, the rest are muted; a click, a tap or Enter chooses it.
  * The focus shows as it does on a button: the chosen one turns to the text colour, the rest get a ring in the accent.
  * `chosen` is read reactively, so a set of them follows a choice kept elsewhere. */
class Choice(label: String, chosen: => Boolean, choose: () => Unit) extends Container {
  // its room about the word (`Theme.density`), read as it is made
  private val padX = Theme.density().of(10.0)
  private val padY = Theme.density().of(4.0)
  private val text = new TextView {
    content @= label
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.0)
    color := (if (chosen) Theme.onAccent() else Theme.text())
    position.left @= padX
    position.top @= padY
  }
  focusable @= true
  radius @= Theme.shape().corner(Theme.shape().chip, 11.0)
  // one of a set, chosen or not
  semantics := Semantics("radio", label = label, checked = Some(chosen))
  size.width := text.size.width + padX * 2.0
  size.height := text.size.height + padY * 2.0
  backgroundColor := {
    if (chosen) (if (focusShown()) FocusLook.groundOf(Theme.text(), Theme.accent()) else Theme.accent())
    else if (focusShown())
      FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Theme.control())
    else if (event.pointer.over()) Theme.controlLit()
    else Theme.control()
  }
  // (chosen, its focus is its fill: the look's ring is drawn round it as well only where the look gives one)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset &&
    FocusLook.ringOutside(this, () => focusShown() && (!chosen || Theme.focusLook().ring.nonEmpty),
      () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth :=
    (if (!ringOut && focusShown() && (!chosen || Theme.focusLook().ring.nonEmpty)) FocusLook.widthOf(2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown() && (!chosen || Theme.focusLook().ring.nonEmpty))
  borderColor := FocusLook.ringOf(Theme.accent())
  children += text
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    choose()
  }
}
