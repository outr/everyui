package everyui.date

import everyui.Color
import everyui.component.types.{FontWeight, SemanticRange, Semantics}
import everyui.component.{Container, TextView}
import everyui.event.{Key, KeyEvent}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One column of a time picker (`TimePicker`): `count` values, `at` the one chosen, each written by `show`, with the
  * one before over it and the one after under it, as a wheel turned to it shows them; round from the last to the first.
  * Up and Down turn it a value, Page Up and Page Down a sixth of the way round, Home and End to its ends, and digits
  * typed go to the value they begin ("4" to 4, "45" to 45); the pointer's wheel turns it, and a click (a tap) on the
  * value before or after goes to it. A screen reader hears it as a spin button named `label`, at its value. */
class TimeWheel(label: String, count: Int, show: Int => String, val at: Var[Int]) extends Container {
  // its rows and width (`Theme.density`) and its words' sizes (`Theme.typeScale`), read as it is made
  private val row: Double = Theme.density().of(40.0)
  private val bigPoints: Double = Theme.typeScale().size(Theme.typeScale().title, 28.0)
  private val smallPoints: Double = Theme.typeScale().size(Theme.typeScale().title, 18.0)
  private def words(offset: Int, big: Boolean): TextView = new TextView {
    // a wheel of two (morning or afternoon) shows the other on its own side, not on both
    content := (if (count <= 2 && (at() + offset < 0 || at() + offset >= count)) ""
      else show(TimeWheel.round(at() + offset, count)))
    font.size @= (if (big) bigPoints else smallPoints)
    font.weight @= (if (big) FontWeight.SemiBold else FontWeight.Normal)
    color := (if (big) Theme.text() else Theme.muted())
  }
  private val before = words(-1, big = false)
  private val now = words(0, big = true)
  private val after = words(1, big = false)

  focusable @= true
  clickFocus @= true
  size.width @= Theme.density().of(72.0)
  size.height @= row * 3.0
  radius @= Theme.shape().of(12.0)
  // its focus lit as the app's lighting says (`Theme.lighting`), in its focus look (`Theme.focusLook`)
  backgroundColor := (if (Theme.lighting().litOn(this)) FocusLook.groundOf(Theme.controlLit(), Theme.raised())
    else Theme.raised())
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => Theme.lighting().litOn(this),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (Theme.lighting().litOn(this) && !ringOut) FocusLook.widthOf(2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => Theme.lighting().litOn(this))
  borderColor := (if (Theme.lighting().litOn(this) && !ringOut) FocusLook.ringOf(Theme.accent()) else Color.Clear)
  List((before, 0), (now, 1), (after, 2)).foreach { case (t, i) =>
    t.position.left := (size.width() - t.size.width()) / 2.0
    t.position.top := row * i + (row - t.size.height()) / 2.0
  }
  children ++= List(before, now, after)
  semantics := Semantics("spinbutton", label = label,
    range = Some(SemanticRange(at().toDouble, 0.0, (count - 1).toDouble, show(at()))))

  /** Turned `by` values (round the wheel). */
  def turn(by: Int): Unit = at @= TimeWheel.round(at() + by, count)

  event.click.attach { e =>
    val y = e.y - absoluteTop
    // (on a wheel of two, only where the other value is shown)
    if (y < row && (count > 2 || at() > 0)) turn(-1)
    else if (y >= row * 2.0 && (count > 2 || at() < count - 1)) turn(1)
  }
  event.pointer.wheel.attach { e =>
    e.consume()
    if (e.y > 0.0) turn(1) else if (e.y < 0.0) turn(-1)
  }

  /** Its keys (`TimeWheel.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[TimeWheel] = TimeWheel.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // a digit, typed rather than a command, goes to the value it begins
  override def keepsEvent(e: KeyEvent): Boolean = typing(e).nonEmpty || super.keepsEvent(e)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysFor(e).orElse(typing(e)).foreach(f => f()))
  private[date] def turnBy(by: Int): Unit = turn(by)
  private[date] def page: Int = math.max(1, count / 6)
  private[date] def last: Int = count - 1

  // digits typed within a moment of each other, and when the last was
  private var typed = ""
  private var typedAt = 0.0

  private def typing(e: KeyEvent): Option[() => Unit] =
    if (e.ctrl || e.meta || e.alt || e.name.length != 1 || !e.name.charAt(0).isDigit) None else Some(() => digit(e.name))

  // the value the digits typed begin, as a number: "4" goes to 4, "45" on within a moment to 45
  private def digit(d: String): Unit = {
    val nowAt = Platform.ticks()
    typed = (if (nowAt - typedAt > 1000.0 || typed.length >= 2) "" else typed) + d
    typedAt = nowAt
    val wanted = typed.toInt
    (0 until count).find(i => show(i).toIntOption.contains(wanted))
      .orElse((0 until count).find(i => show(i).stripPrefix("0").startsWith(typed)))
      .foreach(i => at @= i)
  }

  override def kind: String = "TimeWheel(" + label + ")"
}

object TimeWheel {
  private def command(id: String, word: String, chords: String*)(run: TimeWheel => Unit): KeyCommand[TimeWheel] =
    new KeyCommand[TimeWheel](id, () => Words(word), chords.toList.map(Chord.parse), w => Some(() => run(w)))

  /** Every time wheel's keys (`everyui.seam.Keys`): Up and Down turn it a step ("wheel.up", "wheel.down"), Page Up and
    * Page Down a sixth of the way round ("wheel.pageUp", "wheel.pageDown"), Home and End to its first and last value
    * ("wheel.first", "wheel.last"). A digit, typed, goes to the value it begins. */
  val keys: Keys[TimeWheel] = Keys[TimeWheel](
    command("wheel.up", "keys.up", "ArrowUp", "Shift+ArrowUp")(_.turnBy(-1)),
    command("wheel.down", "keys.down", "ArrowDown", "Shift+ArrowDown")(_.turnBy(1)),
    command("wheel.pageUp", "keys.pageUp", "PageUp", "Shift+PageUp")(w => w.turnBy(-w.page)),
    command("wheel.pageDown", "keys.pageDown", "PageDown", "Shift+PageDown")(w => w.turnBy(w.page)),
    command("wheel.first", "keys.first", "Home", "Shift+Home")(_.at @= 0),
    command("wheel.last", "keys.last", "End", "Shift+End")(w => w.at @= w.last))

  /** `i` round a wheel of `count`. */
  def round(i: Int, count: Int): Int = if (count <= 0) 0 else ((i % count) + count) % count
}
