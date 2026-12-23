package everyui.event

import everyui.perf.Quality

/** A glide that comes to rest exactly `distance` on (pixels, along the content's scroll), slowing as a flick does
  * (`Fling`) but `quicker` times over, a step each of the platform's frames to `roll`, which moves that far and answers
  * how far it went: what a wheel turned to one of its values lands by (`everyui.date.TimeWheel`), where a list's glide
  * stops wherever it has slowed to (`FlingRun`). It is over once it has landed, or is stopped. */
class LandingRun(distance: Double, quicker: Double, roll: Double => Double)
  extends FlingRun(distance / Fling.lasting, roll) {
  private var left = distance

  override def advance(ms: Double): Boolean = gliding && {
    val (step, _) = Fling.step(left / Fling.lasting, ms * quicker / Quality.pace)
    // the last of it, less than anyone sees, at once
    val go = if (math.abs(left - step) < LandingRun.close) left else step
    left = left - go
    if (left == 0.0) stop()
    roll(go)
    gliding
  }
}

object LandingRun {
  /** How near its place, in pixels, a glide has landed. */
  val close: Double = 0.5
}
