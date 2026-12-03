package everyui.color

import everyui.Color
import everyui.component.Container
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}

/** One of a picker's sliders, `width` wide: a track through `stops` (over checks, where it runs to see-through), and a
  * thumb at `at` (0 to 1) showing `thumb`'s colour. A press or a drag along it, and Left and Right while it has the
  * focus, move it by `step` (ten times as far with Shift or Page Up and Down; Home and End to its ends), calling `set`
  * with where it should be. Up and Down leave it, so a remote goes on past it. `label` names it to a screen reader,
  * with `said`, its value in words. */
class ColorSlider(label: String, width: Double, at: => Double, stops: => List[Color], thumb: => Color,
                  said: => String, step: Double = 0.01, checked: Boolean = false)(set: Double => Unit) extends Container {
  // its height, its thumb and its track (`Theme.density`), read as it is made
  private val sliderHeight: Double = Theme.density().of(ColorSlider.height)
  private val knobSize: Double = Theme.density().of(ColorThumb.diameter)
  private val inset: Double = knobSize / 2.0 + 2.0
  private val trackHeight: Double = Theme.density().of(12.0)
  private val track = new ColorTrack(stops)
  private val knob = new ColorThumb(thumb)

  focusable @= true
  clickFocus @= true
  size.width @= width
  size.height @= sliderHeight
  radius @= sliderHeight / 2.0
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.0) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := FocusLook.ringOf(Theme.accent())
  semantics := Semantics("slider", label = label + " " + said)

  track.position.left @= inset
  track.position.top @= (sliderHeight - trackHeight) / 2.0
  track.size.width @= width - inset * 2.0
  track.size.height @= trackHeight
  track.radius @= Theme.shape().of(3.0)
  if (checked) {
    val checks = new ColorChecker(width - inset * 2.0, trackHeight)
    checks.position.left @= inset
    checks.position.top @= track.position.top()
    children += checks
  }
  knob.position.left := inset + Hsv.unit(at) * (width - inset * 2.0) - knobSize / 2.0
  knob.position.top @= (sliderHeight - knobSize) / 2.0
  children ++= List(track, knob)

  private val drag = new ColorDrag(this, (x, _) => set(Hsv.unit((x - inset) / (width - inset * 2.0))))

  /** Its keys (`ColorSlider.keys`), to rebind, unbind or add to here alone. */
  lazy val keys: Keys[ColorSlider.KeyCtx] = ColorSlider.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, new ColorSlider.KeyCtx(this, e))
  override def keysListed: List[everyui.keymap.Command] = keys.listed(new ColorSlider.KeyCtx(this, KeyEvent(Key.Other, "")))
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))

  // moved by `steps` of its step, or set to `to`
  private[color] def moveBy(steps: Double): Unit = set(Hsv.unit(at + step * steps))
  private[color] def moveTo(to: Double): Unit = set(to)

  override def kind: String = "ColorSlider(" + label + ")"
}

object ColorSlider {
  /** What a colour slider's key commands act on: the slider, and the press (Shift moving it ten times as far). */
  final class KeyCtx(val slider: ColorSlider, val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  /** Every colour slider's keys (`everyui.seam.Keys`): Left and Right a step, ten with Shift ("colorSlider.left",
    * "colorSlider.right"), Page Up and Down ten ("colorSlider.pageUp", "colorSlider.pageDown"), Home and End to its ends
    * ("colorSlider.start", "colorSlider.end"). Up and Down leave it. */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("colorSlider.left", "keys.left", "ArrowLeft", "Shift+ArrowLeft")(c =>
      Some(() => c.slider.moveBy(if (c.event.shift) -10.0 else -1.0))),
    command("colorSlider.right", "keys.right", "ArrowRight", "Shift+ArrowRight")(c =>
      Some(() => c.slider.moveBy(if (c.event.shift) 10.0 else 1.0))),
    command("colorSlider.pageUp", "keys.pageUp", "PageUp", "Shift+PageUp")(c => Some(() => c.slider.moveBy(10.0))),
    command("colorSlider.pageDown", "keys.pageDown", "PageDown", "Shift+PageDown")(c => Some(() => c.slider.moveBy(-10.0))),
    command("colorSlider.start", "keys.first", "Home", "Shift+Home")(c => Some(() => c.slider.moveTo(0.0))),
    command("colorSlider.end", "keys.last", "End", "Shift+End")(c => Some(() => c.slider.moveTo(1.0))))

  /** How tall a slider is: room for its thumb and the focus ring round it. */
  val height: Double = 28.0
}
