package everyui.slider

import everyui.component.Container
import everyui.component.types.{SemanticRange, Semantics}
import everyui.event.{KeyEvent, PointerDrag}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.Theme
import reactify.*

/** A value set along a track, as Material's slider: `value` runs from `min` to `max` in steps of `step` (0 runs
  * smoothly), or in `divisions` equal steps with a tick at each. `length` long (bind `size.width`, or `size.height`
  * on a `vertical` one, to change it) and 40 across.
  *
  * A press on the track puts the thumb there and a drag takes it along, the thumb held until the pointer or finger lets
  * go wherever it goes. With the focus, the arrows along it move it a step, Page Up and Page Down a tenth, Home and End
  * to its ends; the arrows across it move the focus on, so on a remote Left and Right set it and Up and Down leave. A
  * horizontal one runs from the right in a right-to-left language, and its arrows with it. `value` changes as it
  * moves; `onChangeEnd` hears the value it came to once a drag lets go, and after each key, for work to do only then
  * (a filter). `showValue` says when the value shows over the thumb, in `format`'s words, which a screen reader
  * hears too, with `label`. `disabled` puts it out of use: faded, and the focus passes it by.
  *
  * {{{
  * val volume = Var(40.0)
  * val slider = new Slider(volume, 0.0, 100.0, step = 1.0, label = "Volume", showValue = ValueLabel.Moving,
  *   format = v => SliderScale.text(v) + "%")
  * slider.onChangeEnd.attach(v => save(v))
  * }}} */
class Slider(val value: Var[Double], min: Double = 0.0, max: Double = 1.0, step: Double = 0.0,
             divisions: Option[Int] = None, length: Double = Slider.length, label: String = "",
             showValue: ValueLabel = ValueLabel.Never, format: Double => String = SliderScale.text,
             vertical: Boolean = false) extends Container {
  val range: SliderScale = SliderScale(min, max, step, divisions)
  /** The value a change came to once it is done: a drag let go, a key pressed. */
  val onChangeEnd: Channel[Double] = Channel[Double]

  // set from the keys since the focus came, which shows the value where it shows while moving
  // its thickness and its thumb's halo (`Theme.density`), read as it is made
  private val thickness = Theme.density().of(Slider.thickness)
  private val halo = Theme.density().of(SliderThumb.halo)
  private val keyed: Var[Boolean] = own(Var(false))
  private val dragged: Var[Boolean] = own(Var(false))
  private val track = new SliderTrack(range, vertical, range.min, value(), !disabled())
  private val thumb = new SliderThumb(SliderTrack.thumb(!disabled()), dragged(), focusShown(), !disabled(), bubble, vertical)

  focusable := !disabled()
  clickFocus @= true
  if (vertical) {
    size.width @= thickness
    size.height @= length
  }
  else {
    size.width @= length
    size.height @= thickness
  }
  track.size.width := size.width()
  track.size.height := size.height()
  if (vertical) {
    thumb.position.left := (size.width() - halo) / 2.0
    thumb.position.top := track.offset(value()) - halo / 2.0
  }
  else {
    thumb.position.left := track.offset(value()) - halo / 2.0
    thumb.position.top := (size.height() - halo) / 2.0
  }
  semantics := Semantics.slider(label, SemanticRange(value(), range.min, range.max, format(value())))
  children ++= List(track, thumb)
  focused.attach(f => if (!f) keyed @= false)

  private val drag = new PointerDrag(this, (x, y) => value @= track.valueAt(x, y), () => {
    dragged @= false
    onChangeEnd @= value()
  }, (_, _) => {
    val take = !disabled()
    if (take) {
      dragged @= true
      keyed @= false
    }
    take
  })

  /** Its keys (`Slider.keys`), to rebind, unbind or add to here alone. */
  lazy val keys: Keys[SliderKey] = Slider.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = if (disabled()) None else keys.find(e, moving)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(moving)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))

  // its value, for its keys: set by one, it shows while moving and the change is done
  private def moving: SliderKey = new SliderKey(range, value(), vertical, v => {
    keyed @= true
    value @= v
    onChangeEnd @= v
  }, None)

  private def bubble: Option[String] = showValue match {
    case ValueLabel.Always => Some(format(value()))
    case ValueLabel.Moving if dragged() || keyed() => Some(format(value()))
    case _ => None
  }

  override def kind: String = "Slider(" + label + ")"
}

object Slider {
  private def command(id: String, word: String, chords: String*)(run: SliderKey => Option[() => Unit]): KeyCommand[SliderKey] =
    new KeyCommand[SliderKey](id, () => Words(word), chords.toList.map(Chord.parse), run)
  // the value moved `by` from where it is, where the slider stands `vertical` as the key needs (None the other way:
  // the arrows across it move the focus on)
  private def step(c: SliderKey, vertical: Boolean, by: Double): Option[() => Unit] =
    if (c.vertical != vertical) None else Some(() => c.to(c.scale.snap(c.now + by)))

  /** Every slider's keys, and a range's thumbs' (`everyui.seam.Keys`): the arrows along it a step, with Shift too (on one
    * lying across, the arrow the words run towards up, "slider.on", the other down, "slider.back", so it runs from the
    * right in a right-to-left language; on one standing, Up up, "slider.up", and Down down, "slider.down"), Page Up and
    * Page Down a tenth ("slider.pageUp", "slider.pageDown"), Home and End to its ends ("slider.start", "slider.end").
    * The arrows across it are left to the focus. */
  val keys: Keys[SliderKey] = Keys[SliderKey](
    command("slider.on", "keys.next", "Onward", "Shift+Onward")(c => step(c, vertical = false, c.scale.keyStep)),
    command("slider.back", "keys.previous", "Backward", "Shift+Backward")(c => step(c, vertical = false, -c.scale.keyStep)),
    command("slider.up", "keys.up", "ArrowUp", "Shift+ArrowUp")(c => step(c, vertical = true, c.scale.keyStep)),
    command("slider.down", "keys.down", "ArrowDown", "Shift+ArrowDown")(c => step(c, vertical = true, -c.scale.keyStep)),
    command("slider.pageUp", "keys.pageUp", "PageUp", "Shift+PageUp")(c => Some(() => c.to(c.scale.snap(c.now + c.scale.pageStep)))),
    command("slider.pageDown", "keys.pageDown", "PageDown", "Shift+PageDown")(c => Some(() => c.to(c.scale.snap(c.now - c.scale.pageStep)))),
    command("slider.start", "keys.first", "Home", "Shift+Home")(c => Some(() => c.to(c.scale.min))),
    command("slider.end", "keys.last", "End", "Shift+End")(c => Some(() => c.to(c.scale.max))))

  /** How long a slider is unless it says. */
  val length: Double = 240.0
  /** How thick a slider's box is: a thumb's halo. */
  val thickness: Double = 40.0
}
