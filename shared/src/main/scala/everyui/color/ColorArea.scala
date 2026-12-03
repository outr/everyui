package everyui.color

import everyui.component.Container
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}
import everyui.{Color, Gradient}
import reactify.*

/** The square of a picker where saturation runs left to right and value (brightness) bottom to top, for `hsv`'s hue,
  * `width` by `height`. A press or a drag sets both; the arrows move the thumb a hundredth of the way (a tenth with
  * Shift), Page Up and Down its brightness a tenth, and Home and End to no colour and to all of it. With a keyboard at
  * hand the arrows are always the area's (Tab leaves it); on a remote, where the arrows are also how the focus moves,
  * OK starts moving the thumb and OK or Back stops, so the focus can pass over it.
  *
  * It is drawn with gradients, so a platform that draws none (a Roku, an Apple TV) has no use for it: ColorPicker
  * shows saturation and value sliders there instead. */
class ColorArea(hsv: Var[Hsv], width: Double, height: Double) extends Container {
  /** Whether the arrows move the thumb, on a remote: OK turns it on and off. */
  val adjusting: Var[Boolean] = own(Var(false))
  private val keyboard: Boolean = Platform.keyboardSupport() && !Platform.remoteNavigation()
  private val white = new Container
  private val black = new Container
  private val knob = new ColorThumb(hsv().color(false))
  // its thumb (`Theme.density`) and its corners (`Theme.shape`), read as it is made
  private val knobSize: Double = Theme.density().of(ColorThumb.diameter)
  private val corner: Double = Theme.shape().of(8.0)

  focusable @= true
  clickFocus @= true
  size.width @= width
  size.height @= height
  radius @= corner
  backgroundColor := hsv().pure
  List(white, black).foreach { layer =>
    layer.size.width @= width
    layer.size.height @= height
    layer.radius @= corner
  }
  white.gradient @= Some(Gradient(90.0, Color.White, Color.White.withAlpha(0.0)))
  black.gradient @= Some(Gradient(0.0, Color.Black, Color.Black.withAlpha(0.0)))
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.0) + (if (adjusting()) 1.0 else 0.0) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := FocusLook.ringOf(Theme.accent())
  semantics := Semantics("slider", label = ColorPicker.saturationLabel + " " + ColorText.percent(hsv().saturation) + ", " +
    ColorPicker.valueLabel + " " + ColorText.percent(hsv().value))
  knob.position.left := hsv().saturation * width - knobSize / 2.0
  knob.position.top := (1.0 - hsv().value) * height - knobSize / 2.0
  children ++= List(white, black, knob)
  focused.attach(f => if (!f) adjusting @= false)

  private val drag = new ColorDrag(this, (x, y) => hsv @= hsv().copy(saturation = Hsv.unit(x / width), value = Hsv.unit(1.0 - y / height)))

  /** Its keys (`ColorArea.keys`), to rebind, unbind or add to here alone. */
  lazy val keys: Keys[ColorArea.KeyCtx] = ColorArea.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, new ColorArea.KeyCtx(this, e))
  override def keysListed: List[everyui.keymap.Command] = keys.listed(new ColorArea.KeyCtx(this, KeyEvent(Key.Other, "")))
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))

  // whether the arrows move the thumb: always with a keyboard at hand, on a remote once OK has started it
  private[color] def arrows: Boolean = keyboard || adjusting()
  // whether OK starts and stops moving the thumb: on a remote
  private[color] def remote: Boolean = !keyboard
  // saturation and value moved by `s` and `v`, or saturation set to `to`
  private[color] def moveBy(s: Double, v: Double): Unit = {
    val now = hsv()
    hsv @= now.copy(saturation = Hsv.unit(now.saturation + s), value = Hsv.unit(now.value + v))
  }
  private[color] def saturate(to: Double): Unit = hsv @= hsv().copy(saturation = to)

  override def kind: String = "ColorArea"
}

object ColorArea {
  /** What an area's key commands act on: the area, and the press (Shift moving it ten times as far). */
  final class KeyCtx(val area: ColorArea, val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)
  // a step of saturation `s` and value `v`, ten with Shift, where the arrows move the thumb
  private def step(c: KeyCtx, s: Double, v: Double): Option[() => Unit] =
    if (!c.area.arrows) None
    else {
      val by = if (c.event.shift) 0.1 else 0.01
      Some(() => c.area.moveBy(s * by, v * by))
    }
  private def when(c: KeyCtx)(f: => Unit): Option[() => Unit] = if (c.area.arrows) Some(() => f) else None

  /** Every colour area's keys (`everyui.seam.Keys`), where the arrows move its thumb (always with a keyboard at hand,
    * on a remote once OK has started it): Left and Right its saturation a hundredth, a tenth with Shift ("color.left",
    * "color.right"), Up and Down its value ("color.up", "color.down"), Page Up and Down its value a tenth
    * ("color.pageUp", "color.pageDown"), Home and End to no colour and all of it ("color.none", "color.full"); and on a
    * remote OK starts and stops moving it ("color.adjust") and Back stops ("color.stop"). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("color.left", "keys.left", "ArrowLeft", "Shift+ArrowLeft")(c => step(c, -1.0, 0.0)),
    command("color.right", "keys.right", "ArrowRight", "Shift+ArrowRight")(c => step(c, 1.0, 0.0)),
    command("color.up", "keys.up", "ArrowUp", "Shift+ArrowUp")(c => step(c, 0.0, 1.0)),
    command("color.down", "keys.down", "ArrowDown", "Shift+ArrowDown")(c => step(c, 0.0, -1.0)),
    command("color.pageUp", "keys.pageUp", "PageUp", "Shift+PageUp")(c => when(c)(c.area.moveBy(0.0, 0.1))),
    command("color.pageDown", "keys.pageDown", "PageDown", "Shift+PageDown")(c => when(c)(c.area.moveBy(0.0, -0.1))),
    command("color.none", "keys.first", "Home", "Shift+Home")(c => when(c)(c.area.saturate(0.0))),
    command("color.full", "keys.last", "End", "Shift+End")(c => when(c)(c.area.saturate(1.0))),
    command("color.adjust", "keys.activate", "Enter", "Shift+Enter")(c =>
      if (c.area.remote) Some(() => c.area.adjusting @= !c.area.adjusting()) else None),
    command("color.stop", "keys.close", "Back", "BrowserBack", "GoBack", "XF86Back")(c => if (c.area.adjusting()) Some(() => c.area.adjusting @= false) else None))
}
