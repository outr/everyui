package everyui.log

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.component.types.{FontWeight, Semantics}
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A level's chip in a `LogPanel`: shown (`on`, the level's colour) or hidden (faint); a click or OK turns it over. */
class LevelChip(val level: LogLevel, on: => Boolean, turn: () => Unit) extends Container {
  private val shows: Val[Boolean] = own(Val(on))
  // its room about the word and its height (`Theme.density`), read as it is made
  private val padX = Theme.density().of(8.0)
  private val words = new TextView {
    content @= LogLevel.name(level)
    font.family @= LogView.face
    font.size @= Theme.typeScale().size(Theme.typeScale().caption, 11.0)
    font.weight @= FontWeight.SemiBold
    color := (if (shows()) Theme.readable(LevelChip.colour(level)) else Theme.muted().withAlpha(0.7))
    position.left @= padX
  }
  words.position.top := (size.height() - words.size.height()) / 2.0

  focusable @= true
  size.width := words.size.width() + padX * 2.0
  size.height @= Theme.density().of(24.0)
  radius @= Theme.shape().corner(Theme.shape().chip, 12.0)
  // (its focus is its fill: the look's ring is drawn as well only where the look gives one)
  private def ringed: Boolean = focusShown() && Theme.focusLook().ring.nonEmpty
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => ringed,
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(1.0))
  borderWidth := (if (ringed && !ringOut) FocusLook.widthOf(1.0) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => ringed)
  borderColor := (if (ringed && !ringOut) FocusLook.ringOf(Theme.accent())
    else if (shows()) LevelChip.colour(level).withAlpha(0.6) else Theme.border())
  backgroundColor := (if (shows()) LevelChip.colour(level).withAlpha(if (focusShown()) 0.3 else 0.14)
    else if (focusShown()) FocusLook.fillOf(Theme.controlLit())
    else if (event.pointer.over()) Theme.controlLit() else Color.Clear)
  semantics := Semantics.switch(LogLevel.name(level), shows())
  tapSlop @= true
  children += words
  event.click.attach { e =>
    e.consume()
    turn()
  }

  override def kind: String = "LevelChip(" + LogLevel.name(level) + ")"
}

object LevelChip {
  /** A level's colour: errors the theme's danger, warnings its warning, information its info, debugging its
    * success, tracing muted. */
  def colour(level: LogLevel): Color = level match {
    case LogLevel.Error => Theme.danger()
    case LogLevel.Warn => Theme.warning()
    case LogLevel.Info => Theme.info()
    case LogLevel.Debug => Theme.success()
    case LogLevel.Trace => Theme.muted()
  }
}
