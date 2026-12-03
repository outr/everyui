package everyui.component

import everyui.Color
import everyui.component.types.Semantics
import everyui.easing.Easing
import everyui.event.{KeyEvent, PointerDrag}
import everyui.i18n.Direction
import everyui.kit.Mirror
import everyui.render.Platform
import everyui.task.*
import everyui.theme.{FocusLook, Theme}
import reactify.*

import scala.concurrent.duration.*

/** On or off, as Material's switch: a track 52 by 32, filled with the accent while `on`, its thumb sliding across and
  * growing as it goes on (and while it is pressed), with `label` before it. A click, a tap, OK, Enter or Space flips
  * it; the thumb can be dragged across too, and lands on the side it is let go nearer. Given a `width`, the label
  * starts at one end and the switch sits at the other, as a line in a list of settings; without one, it is as wide as
  * the two. The focus on it is a ring in the accent. It reads from the right in a right-to-left language, the thumb
  * on the left when on. A screen reader hears it as a switch, with its label and whether it is on. `disabled` puts it
  * out of use: faded, and the focus passes it by.
  *
  * {{{
  * val wifi = new Switch("Wi-Fi", Var(true))
  * wifi.on.attach(v => network.enable(v))
  * }}} */
class Switch(label: String = "", val on: Var[Boolean] = Var(false), width: Option[Double] = None) extends Container {
  // how far on the thumb is drawn: 0 off, 1 on, between while it slides or is dragged
  private val progress: Var[Double] = own(Var(if (on()) 1.0 else 0.0))
  private val pressed: Var[Boolean] = own(Var(false))
  private var sliding: Option[TaskInstance] = None
  private var pressX: Double = 0.0
  private var moved: Boolean = false
  private var releasedAt: Double = -1000.0

  // its room, its least height and how faint it is out of use (`Theme.density`, `Theme.dim`), read as it is made
  private val pad: Double = Theme.density().of(Switch.pad)
  private val gap: Double = Theme.density().of(16.0)
  private val least: Double = Theme.density().of(Switch.height)
  private val faded: Double = Theme.dim().of(Theme.dim().disabled, 0.38)
  private val title = new TextView {
    content @= label
    font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
    color := Theme.text()
  }
  private val track = new Container
  private val knob = new Container

  focusable := !disabled()
  radius @= Theme.shape().of(8.0)
  width match {
    case Some(w) =>
      size.width @= w
      // a long label wraps before the switch rather than running under it
      title.maxWidth @= w - pad * 2.0 - Switch.trackWidth - gap
    case None => size.width := pad * 2.0 + (if (label.isEmpty) 0.0 else title.size.width() + gap) + Switch.trackWidth
  }
  // a wrapped label makes it taller, the switch centred beside it
  size.height := math.max(least, title.size.height() + pad * 2.0)
  opacity := (if (disabled()) faded else 1.0)
  backgroundColor := (if (!disabled() && focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Color.Clear)
    else if (!disabled() && event.pointer.over()) Theme.controlLit() else Color.Clear)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := FocusLook.ringOf(Theme.accent())
  semantics := Semantics.switch(label, on())

  Mirror.place(title, () => size.width(), () => pad)
  title.position.top := (size.height() - title.size.height()) / 2.0
  track.size.width @= Switch.trackWidth
  track.size.height @= Switch.trackHeight
  track.radius @= Switch.trackHeight / 2.0
  Mirror.place(track, () => size.width(), () => size.width() - pad - Switch.trackWidth)
  track.position.top := (size.height() - Switch.trackHeight) / 2.0
  track.backgroundColor := (if (on()) Theme.accent() else Theme.control())
  track.borderWidth := (if (on()) 0.0 else 2.0)
  track.borderColor := Theme.muted()
  knob.size.width := diameter
  knob.size.height := diameter
  knob.radius := diameter / 2.0
  knob.position.left := {
    val middle = Switch.trackHeight / 2.0 + progress() * (Switch.trackWidth - Switch.trackHeight)
    (if (Direction.rtl()) Switch.trackWidth - middle else middle) - diameter / 2.0
  }
  knob.position.top := (Switch.trackHeight - diameter) / 2.0
  knob.backgroundColor := (if (on()) Theme.onAccent() else Theme.muted())
  track.children += knob
  if (label.nonEmpty) children += title
  children += track

  on.attach(v => slide(if (v) 1.0 else 0.0))
  /** Its keys (`Switch.keys`), to rebind, unbind or add to here alone. */
  lazy val keys: everyui.seam.Keys[Switch] = Switch.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysFor(e).foreach(f => f()))
  tapSlop @= true
  // what a screen reader's press, or a platform's click after a tap the drag already took, arrives as
  event.click.attach { e =>
    e.consume()
    if (!disabled() && Platform.ticks() - releasedAt > 400.0) on @= !on()
  }

  private val drag = new PointerDrag(this, (x, _) => follow(x), () => release(), (x, _) => {
    val take = !disabled()
    if (take) {
      pressed @= true
      pressX = x
      moved = false
    }
    take
  })

  private def diameter: Double =
    if (pressed()) Switch.pressedThumb else Switch.offThumb + progress() * (Switch.onThumb - Switch.offThumb)

  // a drag past a few pixels takes the thumb along with it
  private def follow(x: Double): Unit = {
    if (math.abs(x - pressX) > 4.0) moved = true
    if (moved) {
      sliding.foreach(_.cancel())
      val travel = Switch.trackWidth - Switch.trackHeight
      val f = (x - track.position.left() - Switch.trackHeight / 2.0) / travel
      progress @= math.max(0.0, math.min(1.0, if (Direction.rtl()) 1.0 - f else f))
    }
  }

  private def release(): Unit = {
    pressed @= false
    releasedAt = Platform.ticks()
    if (moved) {
      val landed = progress() >= 0.5
      if (landed != on()) on @= landed else slide(if (landed) 1.0 else 0.0)
    }
    else on @= !on()
  }

  private def slide(to: Double): Unit = {
    sliding.foreach(_.cancel())
    sliding = Some(progress.to(to).in(Switch.slideTime).easing(Easing.cubicInOut).start())
  }

  override def kind: String = "Switch(" + label + ")"
}

object Switch {
  /** Every switch's keys (`everyui.seam.Keys`): Enter and Space flip it ("switch.toggle"), once a press (a held key's
    * repeats flip nothing), unless it is disabled. */
  val keys: everyui.seam.Keys[Switch] = everyui.seam.Keys[Switch](
    new everyui.seam.KeyCommand[Switch]("switch.toggle", () => everyui.i18n.Words("keys.toggle"),
      List("Enter", "Shift+Enter", "Space", "Shift+Space").map(everyui.keymap.Chord.parse), s =>
        if (s.disabled()) None else Some(() => if (!Platform.keyRepeat()) s.on @= !s.on())))

  val trackWidth: Double = 52.0
  val trackHeight: Double = 32.0
  /** The thumb's size off, on, and while pressed. */
  val offThumb: Double = 16.0
  val onThumb: Double = 24.0
  val pressedThumb: Double = 28.0
  /** How tall a switch's line is, and the room at its ends. */
  val height: Double = 40.0
  val pad: Double = 8.0
  def slideTime: FiniteDuration = 150.millis
}
