package everyui.i18n

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The character a name is known by where there is no picture: one as people see it, however it is written. */
class InitialSpec extends AnyWordSpec with Matchers {
  "A name's first character" should {
    "be a capital, with its marks" in {
      Initial.of("ada") shouldBe Some("A")
      Initial.of("  \u00e9mile") shouldBe Some("\u00c9")
      Initial.of("e\u0301mile") shouldBe Some("E\u0301")
    }
    "be none for a blank name" in {
      Initial.of("") shouldBe None
      Initial.of(" \u200f\n") shouldBe None
    }
    "stay as it is where its capital is more than one, or is for whole words" in {
      Initial.of("\u00dfe") shouldBe Some("\u00df")
      Initial.of("\u10d0\u10dc\u10d0") shouldBe Some("\u10d0")
    }
    "be the whole of an emoji" in {
      val wave = "\ud83d\udc4b\ud83c\udffd"
      val family = "\ud83d\udc69\u200d\ud83d\udc69\u200d\ud83d\udc67"
      val flag = "\ud83c\uddeb\ud83c\uddf7"
      val heart = "\u2764\ufe0f"
      val key = "1\ufe0f\u20e3"
      List(wave, family, flag, heart, key).foreach(e => Initial.of(e + "Ada") shouldBe Some(e))
      Initial.of(flag + flag) shouldBe Some(flag)
    }
    "be the first read, right to left or left to right" in {
      Initial.of("\u0644\u064e\u064a\u0644\u0649") shouldBe Some("\u0644\u064e")
      Initial.of("\u200f\u05d3\u05e0\u05d4") shouldBe Some("\u05d3")
    }
    "be a syllable where the script writes one in parts" in {
      Initial.of("\u0915\u094d\u0937\u092e\u093e") shouldBe Some("\u0915\u094d\u0937")
      Initial.of("\u1112\u1161\u11ab\u1100\u1173\u11af") shouldBe Some("\u1112\u1161\u11ab")
      Initial.of("\u0e19\u0e49\u0e33") shouldBe Some("\u0e19\u0e49\u0e33")
    }
  }
}
