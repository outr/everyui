package everyui.qt

import everyui.event.KeyEvent
import everyui.focus.Focus
import everyui.keymap.{Chord, Keymap}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A Mac's Option and a letter or a digit on Qt, as the render library tells it (`optionKey` in everyui_qt.cpp): the
  * key's plain letter or digit over the character it types, beside the name. */
class QtOptionKeySpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val alt = 4.0

  // the key `name` pressed and released with Option, typing `types` (0 an accent), `plain` without
  private def press(name: String, plain: Char, types: Int): Int = {
    val said = plain.toInt * 65536.0 + types
    val taken = Host.handle(0L, Ids.KeyDown, alt, said, name)
    Host.handle(0L, Ids.KeyUp, alt, said, name)
    taken
  }

  "Option and a digit" should {
    "run the chord of Alt and that digit, and leave a key with none to the app by its name" in {
      Focus.focused @= None
      var ran = 0
      var heard = List.empty[KeyEvent]
      val off = Focus.onKeyEvent { e =>
        heard = heard :+ e
        false
      }
      Keymap.global.add("first", "First", Chord("1", alt = true))(ran += 1)
      try {
        press("¡", '1', '¡'.toInt) shouldBe 1
        ran shouldBe 1
        press("™", '2', '™'.toInt) shouldBe 0
        press("n", 'n', 0) shouldBe 0
        heard.map(e => (e.name, e.plain, e.alt)) shouldBe List(("™", "2", true), ("n", "n", true))
        ran shouldBe 1
      } finally {
        off()
        Keymap.global.commands @= Nil
      }
    }
  }
}
