package everyui.date

import everyui.Color
import everyui.component.types.{FontWeight, SemanticRange, Semantics}
import everyui.component.{Container, TextView}
import everyui.event.{Flick, Fling, FlingRun, Haptics, Key, KeyEvent, LandingRun, Pointer, PointerDrag, ScrollPress}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.motion.ReduceMotion
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One column of a time picker (`TimePicker`): `count` values, `at` the one chosen, each written by `show`, with the
  * one before over it and the one after under it, as a wheel turned to it shows them; round from the last to the first.
  * Up and Down turn it a value, Page Up and Page Down a sixth of the way round, Home and End to its ends, and digits
  * typed go to the value they begin ("4" to 4, "45" to 45); the pointer's wheel turns it, never scrolling what it is in
  * (with Ctrl it is left alone, a zoom's), and a click (a tap) on the value before or after goes to it. A
  * screen reader hears it as a spin button named `label`, at its value.
  *
  * A finger, or a mouse held down, dragged up or down turns it, its values moving with it, and a flick spins it on,
  * slowing, to rest on a value; let go without one it settles on the nearest, as it does at once where people ask for
  * less motion (`ReduceMotion`). `at` is always the value in the middle: it is set as each comes there, by a drag or a
  * spin as by a key, so what hears it hears every value a frame stops at on the way (a frame of a quick spin may pass
  * several), and what reads it while the wheel still spins has what shows. A press stops a spinning wheel, and a tap
  * that did chooses nothing but the value nearest. The page or the dialog it is in never scrolls under the drag. A
  * wheel of two (morning or afternoon) stops at its ends. A phone ticks as a finger turns it past each value
  * (`everyui.event.Haptics`). */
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
  // how far it is turned past the value in the middle, in pixels, on towards the next (0 at rest, up to half a row
  // either way): its words are drawn that far up
  private val slid: Var[Double] = own(Var(0.0))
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
  if (FocusLook.offset) FocusLook.ringOutside(this, () => Theme.lighting().litOn(this),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (Theme.lighting().litOn(this) && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => Theme.lighting().litOn(this))
  borderColor := (if (Theme.lighting().litOn(this) && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent()) else Color.Clear)
  // its words, in a box of their own that cuts them to the wheel once it is dragged (`readied`): the wheel itself may
  // have its focus ring hang out of it
  private val face = new Container
  face.size.width := size.width()
  face.size.height := size.height()
  private def place(t: TextView, offset: Int): Unit = {
    t.position.left := (size.width() - t.size.width()) / 2.0
    t.position.top := row * (offset + 1) + (row - t.size.height()) / 2.0 - slid()
  }
  place(before, -1)
  place(now, 0)
  place(after, 1)
  face.children ++= List(before, now, after)
  children += face
  semantics := Semantics("spinbutton", label = label,
    range = Some(SemanticRange(at().toDouble, 0.0, (count - 1).toDouble, show(at()))))

  /** Turned `by` values (round the wheel). */
  def turn(by: Int): Unit = go(TimeWheel.round(at() + by, count))

  // to the value `i` at once, from wherever it is turned to
  private[date] def go(i: Int): Unit = {
    rest()
    at @= i
  }

  // the value it was last turned to by a drag or a spin: any other is somebody else's, and it rests on that
  private var mine = at()
  private var run: Option[FlingRun] = None
  follow(at, (i: Int) => if (i != mine) {
    mine = i
    rest()
  })
  onDispose(() => run.foreach(_.stop()))

  /** Whether it is still turning by itself: a flick spinning on, or settling on a value. */
  def spinning: Boolean = run.exists(_.gliding)

  /** How far it is turned past the value in the middle, in pixels (0 at rest). */
  private[everyui] def turned: Double = slid()

  private def halt(): Unit = {
    run.foreach(_.stop())
    run = None
  }

  // still, with its value in the middle
  private def rest(): Unit = {
    halt()
    if (slid() != 0.0) slid @= 0.0
  }

  // turned `by` pixels on (back where less than 0), the value that comes to the middle chosen; and how far it went,
  // which on a wheel of two is no further than its ends
  private def roll(by: Double): Double = {
    val from = slid()
    val place = held(from + by)
    val steps = math.floor(place / row + 0.5).toInt
    val over = place - steps * row
    slid @= (if (math.abs(over) < 0.001) 0.0 else over)
    if (steps != 0) {
      mine = TimeWheel.round(at() + steps, count)
      at @= mine
      if (fingered) Haptics.tick()
    }
    place - from
  }

  // `place`, in pixels past the value in the middle, kept between the ends of a wheel that has them
  private def held(place: Double): Double =
    if (count > 2) place else math.max(-at() * row, math.min((count - 1 - at()) * row, place))

  // let go at `speed` (pixels a millisecond, on towards the next value): spun on as far as that takes it, to the value
  // nearest where it would stop
  private def spin(speed: Double): Unit = {
    val calm = ReduceMotion.on()
    val on = if (calm) 0.0 else Fling.distance(speed) / TimeWheel.spinSlows
    val way = held(math.floor((slid() + on) / row + 0.5) * row) - slid()
    if (calm) roll(way)
    else if (way != 0.0) {
      val landing = new LandingRun(way, if (on == 0.0) TimeWheel.settles else TimeWheel.spinSlows, roll)
      run = Some(landing)
      landing.start()
    }
  }

  // the drag under way: where it was pressed and has got to, how far that has turned the wheel, whether the press
  // stopped it spinning, went further than a tap may, and is a finger's
  private val fling = new Fling
  private var pressX = 0.0
  private var pressY = 0.0
  private var reached = 0.0
  private var pulled = 0.0
  private var stopped = false
  private var strayed = false
  private var fingered = false
  private var releasedAt = -1.0e9

  private def pressed(x: Double, y: Double): Unit = {
    readied()
    stopped = spinning
    halt()
    pressX = x
    pressY = y
    reached = y
    pulled = 0.0
    strayed = false
    fingered = Pointer.finger
    fling.clear()
    fling.at(y, Flick.ticks())
  }

  // (from the first move, as a list follows a finger, and by where the finger is, so one gone past an end finds the
  // wheel again where it left it)
  private def dragged(x: Double, y: Double): Unit = {
    if (!strayed && ScrollPress.beyond(pressX, pressY, x, y)) {
      strayed = true
      // (and its release clicks nothing it is in)
      ScrollPress.scrolled()
    }
    if (y != reached) {
      reached = y
      fling.at(y, Flick.ticks())
      pulled = pulled + roll(pressY - y - pulled)
    }
  }

  private def released(): Unit = {
    releasedAt = Flick.ticks()
    if (strayed) spin(-fling.velocity(releasedAt))
    else if (stopped) spin(0.0)
    else {
      // a tap, however the finger rolled as it pressed
      rest()
      choose(pressY)
    }
  }

  new PointerDrag(this, (x, y) => dragged(x, y), () => released(), (x, y) => {
    pressed(x, y)
    true
  })

  // what a turn between its values shows besides the three at rest, made as it is first pressed (a TV never is): the
  // values two away, coming in at its edges, all of them cut to it, and their sizes going from one to the other as
  // they come to the middle and leave it
  private var ready = false
  private def readied(): Unit = if (!ready) {
    ready = true
    face.clipsToBox @= Some(true)
    val far = List((words(-2, big = false), -2), (words(2, big = false), 2))
    far.foreach { case (t, offset) => place(t, offset) }
    List((before, -1), (now, 0), (after, 1)).foreach { case (t, offset) =>
      t.scale := {
        val away = math.min(1.0, math.abs(offset - slid() / row))
        (bigPoints - (bigPoints - smallPoints) * away) / (if (offset == 0) bigPoints else smallPoints)
      }
    }
    face.children ++= far.map(_._1)
  }

  // a screen reader's press, or a platform's click after a tap the drag already took
  event.click.attach(e => if (Flick.ticks() - releasedAt > 400.0) choose(e.y - absoluteTop))
  // the value `y` down it, where one shows there before or after the one in the middle
  private def choose(y: Double): Unit = {
    // (on a wheel of two, only where the other value is shown)
    if (y < row && (count > 2 || at() > 0)) turn(-1)
    else if (y >= row * 2.0 && (count > 2 || at() < count - 1)) turn(1)
  }
  event.pointer.wheel.attach { e =>
    // (with Ctrl it is a zoom's: the browser's)
    if (e.ctrl) Pointer.leaveWheel(across = true, down = true)
    else {
      e.consume()
      if (e.y > 0.0) turn(1) else if (e.y < 0.0) turn(-1)
    }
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
      .foreach(i => go(i))
  }

  override def kind: String = "TimeWheel(" + label + ")"
}

object TimeWheel {
  /** How much sooner than a list's a wheel's spin slows, and goes that much less far: a flick turns it past some ten
    * values in about a second. */
  private val spinSlows: Double = 2.5
  /** And how much sooner still it settles on the value nearest where it was let go: in a fifth of a second. */
  private val settles: Double = 8.0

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
    command("wheel.first", "keys.first", "Home", "Shift+Home")(_.go(0)),
    command("wheel.last", "keys.last", "End", "Shift+End")(w => w.go(w.last)))

  /** `i` round a wheel of `count`. */
  def round(i: Int, count: Int): Int = if (count <= 0) 0 else ((i % count) + count) % count
}
