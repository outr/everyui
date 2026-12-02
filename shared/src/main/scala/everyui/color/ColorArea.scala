package everyui.color

import everyui.component.Container
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.render.Platform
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
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && !ringOut) FocusLook.widthOf(2.0) + (if (adjusting()) 1.0 else 0.0) else 0.0)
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

  event.key.down.attach(e => key(e))

  override def keepsEvent(e: KeyEvent): Boolean =
    if (keyboard || adjusting()) e.key == Key.ArrowLeft || e.key == Key.ArrowRight || e.key == Key.ArrowUp ||
      e.key == Key.ArrowDown || e.key == Key.PageUp || e.key == Key.PageDown || e.name == "Home" || e.name == "End" ||
      (adjusting() && (e.key == Key.Enter || e.key == Key.Back))
    else e.key == Key.Enter

  private def key(e: KeyEvent): Unit = {
    val by = if (e.shift) 0.1 else 0.01
    val now = hsv()
    if (e.key == Key.ArrowLeft) hsv @= now.copy(saturation = Hsv.unit(now.saturation - by))
    else if (e.key == Key.ArrowRight) hsv @= now.copy(saturation = Hsv.unit(now.saturation + by))
    else if (e.key == Key.ArrowUp) hsv @= now.copy(value = Hsv.unit(now.value + by))
    else if (e.key == Key.ArrowDown) hsv @= now.copy(value = Hsv.unit(now.value - by))
    else if (e.key == Key.PageUp) hsv @= now.copy(value = Hsv.unit(now.value + 0.1))
    else if (e.key == Key.PageDown) hsv @= now.copy(value = Hsv.unit(now.value - 0.1))
    else if (e.name == "Home") hsv @= now.copy(saturation = 0.0)
    else if (e.name == "End") hsv @= now.copy(saturation = 1.0)
    else if (e.key == Key.Enter && !keyboard) adjusting @= !adjusting()
    else if (e.key == Key.Back) adjusting @= false
  }

  override def kind: String = "ColorArea"
}
