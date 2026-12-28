package everyui.qt

/** A mouse wheel's turns as one glide: `first` of each turn at once, and of what is left, as much each frame as the time
  * since the last one says (it falls by half about every 20 ms), so that a notch takes as long on a screen of 144 frames
  * a second as on one of 60, and as it goes on turning its turns add up in one motion rather than each gliding by
  * itself. In all exactly what was turned: the last pixel is told whole. */
private[qt] class WheelGlide {
  private var x = 0.0
  private var y = 0.0
  private var last = 0.0

  /** Turned by `dx`, `dy` at `now` (ms): what of it to tell at once. */
  def turn(dx: Double, dy: Double, now: Double): (Double, Double) = {
    if (done) last = now
    x += dx * (1.0 - WheelGlide.first)
    y += dy * (1.0 - WheelGlide.first)
    (dx * WheelGlide.first, dy * WheelGlide.first)
  }

  /** What to tell on the frame at `now`: the last of it whole. */
  def frame(now: Double): (Double, Double) = {
    // (a frame that took long is not made up for in one leap)
    val part = 1.0 - math.exp(-math.max(1.0, math.min(WheelGlide.most, now - last)) / WheelGlide.time)
    last = now
    val out = if (math.abs(x) < 1.0 && math.abs(y) < 1.0) (x, y) else (x * part, y * part)
    x -= out._1
    y -= out._2
    out
  }

  /** Whether all of it was told. */
  def done: Boolean = x == 0.0 && y == 0.0
}

private[qt] object WheelGlide {
  /** How much of a turn is told at once. */
  val first: Double = 0.4
  /** The time, in milliseconds, in which what is left falls to 1/e of itself. */
  val time: Double = 30.0
  /** The longest a frame counts for, in milliseconds. */
  val most: Double = 34.0
}
