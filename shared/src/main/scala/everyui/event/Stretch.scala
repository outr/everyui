package everyui.event

import everyui.PlatformKind
import everyui.render.Platform

/** What a scroll's content is pulled past its end, as an iPhone's and an iPad's own scrolls give under a finger: the
  * further it is dragged the less it follows (`band`), and let go it springs back (`release`); a flick that reaches an
  * end goes a little past it and comes back (`hit`). The numbers are UIScrollView's: a rubber band of 0.55 against the
  * length of the view, and a critically damped spring ten a second stiff.
  *
  * The scroll's own offset never leaves its content: this is only how much further the content is drawn (`pulled`, above 0
  * past the end, below 0 before the start), so what follows the offset (a fade, what is culled, a list's first row)
  * knows nothing of it. `extent` is how long the view is along the scroll, `moved` is called as `pulled` changes, and
  * `inward` is given the speed left (pixels a millisecond) where a flick back in carries the content on past its end.
  * Made only where the platform's scrolls do so (`on`). */
class Stretch(extent: () => Double, moved: () => Unit, inward: Double => Unit) {
  // how far past the end the finger has gone, and how far that draws the content
  private var raw = 0.0
  private var shown = 0.0
  // the spring under way: how fast it goes, when it last moved, and which it is, so one since stopped moves nothing
  private var speed = 0.0
  private var last = -1.0
  private var springs = false
  private var turn = 0
  /** Told as it starts to spring and as it has come to rest or is caught. */
  private[everyui] var heard: Boolean => Unit = (_: Boolean) => ()

  /** How far past its end the content is drawn now. */
  def pulled: Double = shown

  /** Whether it is springing back. */
  def springing: Boolean = springs

  /** The finger `by` past the end (0: within the content). */
  def pull(by: Double): Unit = {
    raw = by
    show(Stretch.band(by, extent()))
  }

  /** The finger `by` further on: what of it is left for the content, once what it was past an end is taken back. */
  def take(by: Double): Double =
    if (raw == 0.0 || by == 0.0 || (raw > 0.0) == (by > 0.0)) by
    else {
      val left = raw + by
      if (left != 0.0 && (left > 0.0) == (raw > 0.0)) {
        pull(left)
        0.0
      }
      else {
        pull(0.0)
        left
      }
    }

  /** The finger `by` further past the end, which the content could not go. */
  def more(by: Double): Unit = if (by != 0.0) pull(raw + by)

  /** Caught where it is by a finger put down: how far past the end that finger would have had to go. */
  def hold(): Double = {
    halt()
    raw = Stretch.unband(shown, extent())
    raw
  }

  /** The finger lifted going at `v` (pixels a millisecond, along the content's scroll): it springs back, from where it
    * is drawn and as fast as that was going. */
  def release(v: Double): Unit = if (shown != 0.0) spring(v * Stretch.give(raw, extent()))

  /** A flick reached the end still going at `v`. */
  def hit(v: Double): Unit = if (v != 0.0) spring(v)

  private def spring(v: Double): Unit = {
    raw = 0.0
    if (everyui.perf.Quality.glides) {
      speed = v
      last = -1.0
      turn += 1
      val mine = turn
      if (!springs) {
        springs = true
        heard(true)
      }
      Platform.nextFrame(() => frame(mine))
    }
    else {
      halt()
      show(0.0)
    }
  }

  private def frame(mine: Int): Unit = if (springs && mine == turn) {
    val now = Flick.ticks()
    // (a frame that stalled does not throw it, as a fling's does not: FlingRun)
    val ms = if (last < 0.0) 1000.0 / 60.0 else math.max(0.0, math.min(100.0, now - last))
    last = now
    if (advance(ms)) Platform.nextFrame(() => frame(mine))
  }

  /** `ms` on: whether it goes on after it. */
  private[everyui] def advance(ms: Double): Boolean = springs && {
    val (x, v) = Stretch.step(shown, speed, ms / everyui.perf.Quality.pace)
    // back in, past the end it came from: the content goes on by itself, where it is still going
    val crossed = (shown > 0.0 && x <= 0.0) || (shown < 0.0 && x >= 0.0)
    speed = v
    if (crossed || (math.abs(x) < Stretch.close && math.abs(v) < Fling.rest)) {
      halt()
      show(0.0)
      if (crossed && math.abs(v) >= Fling.slowest) inward(v)
    }
    else show(x)
    springs
  }

  private def halt(): Unit = if (springs) {
    springs = false
    turn += 1
    heard(false)
  }

  private def show(to: Double): Unit = if (to != shown) {
    shown = to
    moved()
  }
}

object Stretch {
  /** Whether the platform's own scrolls give past their ends, and show a thin mark of where they are as they go, drawn
    * by the platform (`RenderNode.setScrolled`): an iPhone's and an iPad's. A spec sets it. */
  private[everyui] var on: () => Boolean = () => Platform.kind == PlatformKind.IOS

  /** How much of a finger's first pixel past an end the content follows: UIScrollView's. */
  val share: Double = 0.55
  /** How much of its pull the spring loses a millisecond, as a power of e: a critically damped spring of stiffness 100. */
  val pace: Double = 0.01
  /** Nearer its place than this, in pixels, it has come back. */
  val close: Double = 0.25

  /** How far past its end a view `length` long draws its content for a finger `by` past it: never as far as its
    * length. */
  def band(by: Double, length: Double): Double =
    if (by == 0.0 || length <= 0.0) 0.0
    else {
      val far = math.abs(by)
      val drawn = (1.0 - 1.0 / (far * share / length + 1.0)) * length
      if (by < 0.0) -drawn else drawn
    }

  /** How far the finger went for content drawn `drawn` past its end: `band` the other way. */
  def unband(drawn: Double, length: Double): Double =
    if (drawn == 0.0 || length <= 0.0) 0.0
    else {
      val d = math.min(math.abs(drawn), length * 0.99)
      val far = length / share * d / (length - d)
      if (drawn < 0.0) -far else far
    }

  /** How much of the finger's speed the content has, with the finger `by` past the end. */
  def give(by: Double, length: Double): Double =
    if (length <= 0.0) 0.0
    else {
      val k = math.abs(by) * share / length + 1.0
      share / (k * k)
    }

  /** The spring `ms` on from `x` past the end, going at `v` (pixels a millisecond): where it is, and how fast it goes. */
  def step(x: Double, v: Double, ms: Double): (Double, Double) = {
    val b = v + pace * x
    val left = math.exp(-pace * ms)
    ((x + b * ms) * left, (v - pace * b * ms) * left)
  }
}
