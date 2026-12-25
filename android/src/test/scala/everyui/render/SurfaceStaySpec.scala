package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a video is drawn into, kept while its view is out of the window for a moment (`SurfaceStay`): a transcript's row
  * taken out and put back as its film began was a black box for good now and then. */
class SurfaceStaySpec extends AnyWordSpec with Matchers {
  "What a video is drawn into" should {
    "be put back with a view back within the moment, and not let go after it" in {
      val stay = new SurfaceStay
      val first = stay.leaves(keep = true)
      stay.kept shouldBe true
      stay.returns() shouldBe true
      stay.kept shouldBe false
      stay.over(first) shouldBe false
    }
    "be let go once, when the moment passes with the view still out" in {
      val stay = new SurfaceStay
      val first = stay.leaves(keep = true)
      stay.over(first) shouldBe true
      stay.kept shouldBe false
      stay.over(first) shouldBe false
      stay.returns() shouldBe false
    }
    "be kept its own moment by a view out again, whatever was left of the last one" in {
      val stay = new SurfaceStay
      val first = stay.leaves(keep = true)
      stay.returns() shouldBe true
      val second = stay.leaves(keep = true)
      stay.over(first) shouldBe false
      stay.kept shouldBe true
      stay.over(second) shouldBe true
    }
    "not be kept with no player to keep it for" in {
      val stay = new SurfaceStay
      val first = stay.leaves(keep = false)
      stay.kept shouldBe false
      stay.over(first) shouldBe false
      stay.returns() shouldBe false
    }
  }

  "A view in the window for the first time" should {
    "have nothing to put back" in {
      new SurfaceStay().returns() shouldBe false
    }
  }
}
