package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A wheel's glide (`WheelGlide`) by a clock of the spec's own: what is turned is told in all, exactly, a notch's eighths
  * as a notch's; it is as far along after the same time whatever the screen's rate; and a frame that took long is not
  * made up for in one leap. */
class WheelGlideSpec extends AnyWordSpec with Matchers {
  // the glide run at a frame every `ms`, turned as `turns` say (when, how far): how far it had gone at each frame
  private def run(ms: Double, turns: List[(Double, Double)]): Vector[(Double, Double)] = {
    val g = new WheelGlide
    var left = turns
    var gone = 0.0
    var out = Vector.empty[(Double, Double)]
    var now = 0.0
    while (left.nonEmpty || !g.done) {
      while (left.nonEmpty && left.head._1 <= now) {
        gone += g.turn(0.0, left.head._2, left.head._1)._2
        left = left.tail
      }
      now += ms
      if (!g.done) gone += g.frame(now)._2
      out = out :+ (now, gone)
    }
    out
  }

  "A wheel's glide" should {
    "go exactly as far as it was turned, a notch at once or in eighths" in {
      run(16.0, List((0.0, 120.0))).last._2 shouldBe 120.0 +- 1e-9
      run(16.0, (0 until 8).toList.map(i => (i * 20.0, 15.0))).last._2 shouldBe 120.0 +- 1e-9
      run(16.0, (0 until 80).toList.map(i => (i * 6.25, -15.0))).last._2 shouldBe -1200.0 +- 1e-9
    }
    "be as far along after the same time at 60 frames a second as at 120" in {
      val slow = run(16.0, List((0.0, 120.0))).toMap
      val fast = run(8.0, List((0.0, 120.0))).toMap
      List(16.0, 32.0, 48.0, 64.0).foreach(t => fast(t) shouldBe slow(t) +- 0.01)
    }
    "move on by no more than two frames' worth after one that took long" in {
      val g = new WheelGlide
      g.turn(0.0, 100.0, 0.0)._2 shouldBe 40.0
      val (_, y) = g.frame(300.0)
      y shouldBe 60.0 * (1.0 - math.exp(-WheelGlide.most / WheelGlide.time)) +- 1e-9
    }
    "turn back at once as the wheel is" in {
      val g = new WheelGlide
      g.turn(0.0, 100.0, 0.0)
      g.turn(0.0, -100.0, 5.0)
      g.done shouldBe true
    }
  }
}
