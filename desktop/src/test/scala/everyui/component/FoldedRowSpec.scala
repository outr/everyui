package everyui.component

import everyui.{FxSpec, ui}
import reactify.*

/** A button whose words are wider than the card it is in, beside other words in a row given no width, in a column given
  * none, filled once it is on the screen: its words wrap in the room the row's others leave, and nothing runs past the
  * card. */
class FoldedRowSpec extends FxSpec {
  "A long button in a row filled later" should {
    "keep to the card, its words wrapped" in {
      val (box, slot) = fx {
        val slot = Column(6.0)()
        val box = Column(10.0, padding = 16.0)(slot)
        box.size.width := 340.0
        ui.children.clear()
        ui.children += box
        (box, slot)
      }
      try {
        val long = fx {
          val b = new Button("▸ On Thu, 31 Dec 2026 at 23:31, Priya Raman <priya@example.com> wrote:", () => (),
            ButtonStyle.Text, None, 12.0)
          slot.children += Row(4.0, middle = true)(b, TextView("read only", 11.0), new IconButton(everyui.font.MaterialIcon.MoreVert, "More"))
          b
        }
        eventually(long.size.width() <= 308.0) shouldBe true
        val kept = fx(long.size.width())
        fx(long.size.height()) should be > 30.0
        // and it stays so
        (1 to 20).foreach(_ => fx(()))
        fx(long.size.width()) shouldBe kept
      }
      finally fx(ui.children.clear())
    }
  }
}
