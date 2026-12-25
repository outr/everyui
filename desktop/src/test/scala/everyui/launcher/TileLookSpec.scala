package everyui.launcher

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a quick settings tile says (`TileLook`), and what came of asking for one (`TileAnswer`). */
class TileLookSpec extends AnyWordSpec with Matchers {
  private val declared = TileLook("Quick chat", "", "/chat/new")

  "A tile" should {
    "be as the build declares it until it is set, and where it is set to nothing" in {
      TileLook("", "", "").over(declared) shouldBe declared
      TileLook(" ", "With Ada", "").over(declared) shouldBe TileLook("Quick chat", "With Ada", "/chat/new")
    }
    "be as it was set" in {
      TileLook("Ada", "A short one", "/chat/new/ada").over(declared) shouldBe TileLook("Ada", "A short one", "/chat/new/ada")
    }
  }

  "Android's answer" should {
    "be read as it numbers them, its errors as not asked" in {
      TileAnswer.of(2) shouldBe TileAnswer.Added
      TileAnswer.of(1) shouldBe TileAnswer.Already
      TileAnswer.of(0) shouldBe TileAnswer.Refused
      List(1000, 1001, 1002, 1003, 1004, 1005).foreach(code => TileAnswer.of(code) shouldBe TileAnswer.NotAsked)
    }
  }
}
