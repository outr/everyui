package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Which field's keyboard is asked for again as the window gains the focus (`KeyboardAsk`): one refused while the window
  * had not the focus, once, while it is still typed in; Voidcraft's quick chat, opened from an icon, asked for its
  * composer's before then and never had it. */
class KeyboardAskSpec extends AnyWordSpec with Matchers {
  "A keyboard refused while the window had not the focus" should {
    "be asked for again as the window gains it, once" in {
      val ask = new KeyboardAsk[String]
      ask.asked("composer", shown = false, focused = false)
      ask.again(_ => true) shouldBe Some("composer")
      ask.again(_ => true) shouldBe None
    }
    "not be asked for a field no longer typed in, nor kept for later" in {
      val ask = new KeyboardAsk[String]
      ask.asked("composer", shown = false, focused = false)
      ask.again(_ => false) shouldBe None
      ask.again(_ => true) shouldBe None
    }
    "be the last field's asked for" in {
      val ask = new KeyboardAsk[String]
      ask.asked("name", shown = false, focused = false)
      ask.asked("password", shown = false, focused = false)
      ask.again(_ => true) shouldBe Some("password")
    }
    "be asked for again where the window lost the focus once more before the second ask" in {
      val ask = new KeyboardAsk[String]
      ask.asked("composer", shown = false, focused = false)
      ask.again(_ => true) shouldBe Some("composer")
      ask.asked("composer", shown = false, focused = false)
      ask.again(_ => true) shouldBe Some("composer")
    }
  }

  "A keyboard that is not brought back" should {
    "be one that was shown, which the person may have put away since" in {
      val ask = new KeyboardAsk[String]
      ask.asked("composer", shown = false, focused = false)
      ask.asked("composer", shown = true, focused = true)
      ask.again(_ => true) shouldBe None
    }
    "be one refused in a window that had the focus, which another focus would not change" in {
      val ask = new KeyboardAsk[String]
      ask.asked("composer", shown = false, focused = true)
      ask.again(_ => true) shouldBe None
    }
    "be one never asked for" in {
      new KeyboardAsk[String].again(_ => true) shouldBe None
    }
  }
}
