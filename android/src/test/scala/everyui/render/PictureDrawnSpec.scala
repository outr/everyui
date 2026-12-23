package everyui.render

import everyui.image.PictureDrawn
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What an image view is said to draw (`PictureDrawn`), driven as `RenderNode.setImageSource` drives it: a bitmap that
  * failed is told, with whether the one before it is still drawn, and an answer to an address asked for before another
  * is neither drawn nor told. */
class PictureDrawnSpec extends AnyWordSpec with Matchers {
  /** One with what it told, the latest first. */
  private class Heard {
    val drawn = new PictureDrawn
    var told: List[(Boolean, Boolean)] = Nil
    drawn.hear((had, older) => told = (had, older) :: told)
  }

  "A picture let go and asked for again" should {
    "be told as not drawn where it fails, nothing being drawn, and as drawn once a later try has it" in {
      val h = new Heard
      h.drawn.ask("a")
      h.drawn.coming shouldBe true
      h.drawn.came("a", true) shouldBe true
      h.drawn.coming shouldBe false
      h.drawn.ask("")
      h.drawn.coming shouldBe false
      h.drawn.ask("a")
      h.drawn.coming shouldBe true
      h.drawn.came("a", false) shouldBe false
      h.drawn.coming shouldBe false
      h.told shouldBe List((false, false), (true, false))
      h.drawn.ask("a")
      h.drawn.came("a", true) shouldBe true
      h.told.head shouldBe ((true, false))
    }
  }

  "A picture asked for in place of one drawn" should {
    "leave it drawn while it is on its way and where it fails" in {
      val h = new Heard
      h.drawn.ask("a")
      h.drawn.came("a", true)
      h.drawn.ask("b")
      h.drawn.coming shouldBe false
      h.drawn.came("b", false) shouldBe false
      h.told.head shouldBe ((false, true))
    }

    "be the only one drawn or told, whenever the answer to the one before comes" in {
      val h = new Heard
      h.drawn.ask("a")
      h.drawn.ask("b")
      h.drawn.came("a", true) shouldBe false
      h.drawn.came("a", false) shouldBe false
      h.told shouldBe Nil
      h.drawn.came("b", true) shouldBe true
      h.drawn.ask("")
      h.drawn.came("b", true) shouldBe false
      h.told shouldBe List((true, false))
    }
  }

  "Nobody" should {
    "be told once it is no longer heard" in {
      val h = new Heard
      h.drawn.ask("a")
      h.drawn.hear(null)
      h.drawn.came("a", true) shouldBe true
      h.told shouldBe Nil
    }
  }
}
