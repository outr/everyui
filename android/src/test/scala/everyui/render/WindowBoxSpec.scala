package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The whole window in the units of the render root laid out inside a phone's bars (`WindowBox`): what is drawn behind
  * the bars reaches every edge of it, whatever the density leaves over. */
class WindowBoxSpec extends AnyWordSpec with Matchers {
  "A phone's window about its root" should {
    "start above and left of the root by what the bars and a cutout take" in {
      val upright = WindowBox.of(0.0, 105.0, 1080.0, 2400.0, 2.625)
      upright.x shouldBe 0.0
      upright.y shouldBe -40.0
      val turned = WindowBox.of(105.0, 0.0, 2400.0, 1080.0, 2.625)
      turned.x shouldBe -40.0
      turned.y shouldBe 0.0
    }
    "reach its far edges at any density, by no more than a unit past them" in {
      for (scale <- List(1.0, 1.5, 2.0, 2.625, 2.75, 3.0, 3.5); (wide, high) <- List((1080.0, 2400.0), (2208.0, 1840.0))) {
        val box = WindowBox.of(63.0, 105.0, wide, high, scale)
        withClue(s"$wide by $high at $scale: ") {
          63.0 + box.right * scale should be >= wide - 0.01
          63.0 + box.right * scale should be < wide + scale
          105.0 + box.bottom * scale should be >= high - 0.01
          105.0 + box.bottom * scale should be < high + scale
        }
      }
    }
    "be the window itself, exactly, where it falls on whole units" in {
      WindowBox.of(0.0, 0.0, 1080.0, 2400.0, 3.0) shouldBe everyui.spatial.Rect(0.0, 0.0, 360.0, 800.0)
    }
  }
}
