package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class MovingSizeSpec extends AnyWordSpec with Matchers {
  "A moving picture" should {
    "be asked for at the size it is drawn, larger or smaller than its own" in {
      MovingSize.target(400, 300, 200, 150) shouldBe ((200, 150))
      MovingSize.target(400, 300, 800, 600) shouldBe ((800, 600))
    }

    "be asked for at its own size where nothing says how large it is drawn" in {
      MovingSize.target(400, 300, 0, 0) shouldBe ((400, 300))
      MovingSize.target(400, 300, 200, 0) shouldBe ((400, 300))
    }

    "have its frames kept within the most pixels, in proportion" in {
      Seq((0, 0), (9000, 200), (8000, 6000)).foreach { case (wide, high) =>
        val (w, h) = MovingSize.target(8000, 6000, wide, high)
        MovingSize.smaller(8000, 6000, w, h) shouldBe true
        w.toLong * h.toLong should be <= MovingSize.mostPixels
        w.toDouble / h.toDouble shouldBe (4.0 / 3.0 +- 0.01)
      }
    }

    "not be played where it is a GIF too large to hold at its own size" in {
      MovingSize.plays(true, 480, 270) shouldBe true
      MovingSize.plays(true, 8000, 6000) shouldBe false
      MovingSize.plays(false, 8000, 6000) shouldBe true
      MovingSize.plays(false, 0, 0) shouldBe false
    }

    "be decoded again only for a view a good deal larger" in {
      MovingSize.outgrown(200, 150, 200, 150) shouldBe false
      MovingSize.outgrown(200, 150, 220, 165) shouldBe false
      MovingSize.outgrown(200, 150, 400, 300) shouldBe true
      MovingSize.outgrown(200, 150, 0, 0) shouldBe false
    }
  }
}
