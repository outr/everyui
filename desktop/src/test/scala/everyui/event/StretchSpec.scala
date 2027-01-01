package everyui.event

import everyui.FxSpec

/** How a scroll gives past its ends under a finger and springs back, by UIScrollView's numbers. Each case's spring is
  * stepped by hand in one turn of the FX thread, so the platform's own frames never come between. */
class StretchSpec extends FxSpec {
  private class Given(length: Double = 600.0) {
    var moves: Int = 0
    var inward: Option[Double] = None
    var heard: List[Boolean] = Nil
    val stretch = new Stretch(() => length, () => moves += 1, v => inward = Some(v))
    stretch.heard = on => heard = heard :+ on
  }

  "A stretch" should {
    "follow the finger less the further it goes, and never as far as the view is long" in {
      Stretch.band(0.0, 400.0) shouldBe 0.0
      Stretch.band(1.0, 400.0) shouldBe 0.55 +- 0.01
      Stretch.band(100.0, 400.0) shouldBe 48.35 +- 0.01
      Stretch.band(-100.0, 400.0) shouldBe -48.35 +- 0.01
      Stretch.band(1.0e6, 400.0) should be < 400.0
      Stretch.band(100.0, 0.0) shouldBe 0.0
    }
    "know how far the finger would have gone for what is drawn" in {
      List(-700.0, -20.0, 0.0, 3.0, 250.0).foreach(by =>
        Stretch.unband(Stretch.band(by, 400.0), 400.0) shouldBe by +- 0.001)
    }
    "take back what is past an end before the content moves" in fx {
      val g = new Given
      g.stretch.more(-30.0)
      g.stretch.pulled shouldBe Stretch.band(-30.0, 600.0)
      g.stretch.take(-5.0) shouldBe -5.0
      g.stretch.take(10.0) shouldBe 0.0
      g.stretch.pulled shouldBe Stretch.band(-20.0, 600.0)
      g.stretch.take(50.0) shouldBe 30.0
      g.stretch.pulled shouldBe 0.0
      g.stretch.take(7.0) shouldBe 7.0
    }
    "go past an end it is flicked into and come back, never through it" in fx {
      val g = new Given
      g.stretch.hit(2.0)
      var most = 0.0
      var ms = 0.0
      while (g.stretch.advance(8.0) && ms < 5000.0) {
        g.stretch.pulled should be >= 0.0
        most = math.max(most, g.stretch.pulled)
        ms += 8.0
      }
      // as far as a critically damped spring of stiffness 100 goes: its speed over 10 e a second
      most shouldBe 73.6 +- 0.5
      ms should be < 1200.0
      g.stretch.pulled shouldBe 0.0
      g.inward shouldBe None
      g.heard shouldBe List(true, false)
    }
    "carry the content on where it is flicked back in" in fx {
      val g = new Given
      g.stretch.pull(100.0)
      g.stretch.release(-6.0)
      while (g.stretch.advance(8.0)) ()
      g.stretch.pulled shouldBe 0.0
      g.inward.exists(_ < -Fling.slowest) shouldBe true
    }
    "stay where a finger catches it" in fx {
      val g = new Given
      g.stretch.pull(200.0)
      g.stretch.release(0.0)
      g.stretch.advance(50.0) shouldBe true
      val at = g.stretch.pulled
      g.stretch.hold() shouldBe Stretch.unband(at, 600.0) +- 0.001
      g.stretch.springing shouldBe false
      g.stretch.advance(50.0) shouldBe false
      g.stretch.pulled shouldBe at
    }
  }

  "A flick" should {
    "say the speed it had where it came to an end, and none where it came to rest" in fx {
      var left = 100.0
      val short = new FlingRun(2.0, (d: Double) => {
        val went = math.min(left, d)
        left -= went
        went
      })
      var told: List[Double] = Nil
      short.ended = v => told = told :+ v
      while (short.advance(16.0)) ()
      told.length shouldBe 1
      told.head shouldBe 1.8 +- 0.1
      var rested: List[Double] = Nil
      val long = new FlingRun(0.5, (d: Double) => d)
      long.ended = v => rested = rested :+ v
      while (long.advance(16.0)) ()
      rested shouldBe List(0.0)
    }
  }
}
