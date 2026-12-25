package everyui.keymap

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A key's letter or digit whatever is held with it, on the person's own layout (KeyLayout): as the browser says the
  * layout, as their presses have told it, or as a US keyboard has it. */
class KeyLayoutSpec extends AnyWordSpec with Matchers {
  "A layout nothing is known of" should {
    "be the US keyboard's" in {
      val layout = new KeyLayout
      layout.plain("KeyT") shouldBe "t"
      layout.plain("Digit7") shouldBe "7"
      List("Semicolon", "ArrowLeft", "Numpad7", "Space", "").map(layout.plain) shouldBe List("", "", "", "", "")
    }
  }

  "A layout the browser says" should {
    "name each key by it, a digit's by its digit" in {
      val layout = new KeyLayout
      layout.laid(Map("KeyQ" -> "a", "KeyA" -> "q", "KeyM" -> ",", "Semicolon" -> "m", "Digit1" -> "&"))
      layout.plain("KeyQ") shouldBe "a"
      layout.plain("KeyA") shouldBe "q"
      layout.plain("KeyM") shouldBe ""
      layout.plain("Semicolon") shouldBe "m"
      layout.plain("Digit1") shouldBe "1"
      // a key it says nothing of
      layout.plain("KeyT") shouldBe "t"
    }
    "be asked again once where a press shows another" in {
      val layout = new KeyLayout
      layout.laid(Map("KeyQ" -> "q", "KeyW" -> "w"))
      layout.heard("KeyW", "w", shift = false) shouldBe false
      layout.heard("KeyQ", "a", shift = false) shouldBe true
      layout.heard("KeyQ", "a", shift = false) shouldBe false
    }
  }

  "A layout learnt from presses" should {
    "name the keys pressed by what they typed" in {
      val layout = new KeyLayout
      layout.heard("KeyQ", "a", shift = false)
      layout.heard("KeyZ", "W", shift = true)
      layout.heard("KeyM", ",", shift = false)
      layout.plain("KeyQ") shouldBe "a"
      layout.plain("KeyZ") shouldBe "w"
      layout.plain("KeyM") shouldBe ""
    }
    "learn nothing from a mark typed with Shift, nor from a key with a name" in {
      val layout = new KeyLayout
      layout.heard("KeyM", "?", shift = true)
      layout.heard("KeyN", "Dead", shift = false)
      layout.plain("KeyM") shouldBe "m"
      layout.plain("KeyN") shouldBe "n"
    }
    "keep a Latin letter with a mark, and give another script's key its US letter" in {
      val layout = new KeyLayout
      layout.heard("Semicolon", "ö", shift = false)
      layout.heard("KeyT", "е", shift = false)   // a Russian keyboard's, which looks like a Latin e
      layout.plain("Semicolon") shouldBe "ö"
      layout.plain("KeyT") shouldBe "t"
    }
  }
}
