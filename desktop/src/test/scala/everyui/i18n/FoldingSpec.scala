package everyui.i18n

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Words looked for with no regard to case or accents. */
class FoldingSpec extends AnyWordSpec with Matchers {
  "Words" should {
    "be found whatever their case and accents" in {
      List("Zoë" -> "zoe", "Łódź" -> "LODZ", "Straße" -> "strasse", "Zoe" -> "ZOË", "Zoe\u0308" -> "zoë",
        "İstanbul" -> "istanbul", "Σοφία Νίκος" -> "σοφια νικοσ", "أحمد" -> "احمد", "李雷" -> "李")
        .foreach((text, sought) => withClue(text)(Folding.finds(text, sought) shouldBe true))
    }
    "be found in any order, each of them" in {
      Folding.finds("Ada Lovelace", "love ada") shouldBe true
      Folding.finds("Ada Lovelace", "ada grace") shouldBe false
    }
    "all be found by none" in {
      Folding.finds("Ada", "  ") shouldBe true
      Folding.finds("", "") shouldBe true
    }
  }
  "Every letter with a mark" should {
    "be the letter Unicode has it as" in {
      import java.text.Normalizer
      val letters = ((0x00c0 to 0x024f) ++ (0x0400 to 0x04ff) ++ (0x1e00 to 0x1eff)).map(_.toChar)
      letters.filter(_.isLower).foreach { c =>
        val apart = Normalizer.normalize(c.toString, Normalizer.Form.NFD)
        if (apart.length > 1) withClue(c.toString)(Folding(c.toString) shouldBe Folding(apart))
      }
    }
  }
}
