package everyui.render

import everyui.component.Modal
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.menu.{Menu, MenuItem, MenuRow}
import everyui.{FxSpec, ui}
import javafx.scene.input.{MouseButton, MouseEvent}

/** Whether a pointer event came of the pointer moving (`Pointer.moved`), and what moves the focus as the pointer comes
  * onto something heeding it: an entry of a menu that slid under a still pointer (as the keys scroll a row of cards
  * under a TV's resting pointer, which NaboTV's Home ran along on its own) takes neither the focus nor the light; one
  * the pointer moves onto takes the focus. */
class PointerMovedSpec extends FxSpec {
  // a mouse event of `kind` on `row`, the pointer at `x`, `y` on the screen, as JavaFX gives it
  private def mouse(row: MenuRow, kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit = fx {
    javafx.event.Event.fireEvent(row.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.NONE, 0, false, false,
      false, false, false, false, false, false, false, true, null))
  }

  "Pointer.moved" should {
    "hold only where the pointer has gone a pixel from where its own last event put it" in {
      val said = fx {
        def at(x: Double, y: Double, own: Boolean): Boolean = {
          Pointer.at(x, y, own)
          Pointer.moved
        }
        // (somewhere known, far off, then a place to start from)
        at(-10000.0, -10000.0, own = true)
        val all = List(
          at(500.0, 500.0, own = true),
          // what came under it there: an over, an enter, at the same place, or rounded
          at(500.0, 500.0, own = false),
          at(500.4, 499.7, own = false),
          // the pointer moved onto something
          at(520.0, 500.0, own = false),
          // a move to where it was is none; one crept along a fraction at a time is, once it has come a pixel
          at(500.0, 500.0, own = true),
          at(500.6, 500.0, own = true),
          at(501.2, 500.0, own = true),
          at(501.2, 500.0, own = false))
        Pointer.told(true)
        all :+ Pointer.moved
      }
      said shouldBe List(true, false, false, true, false, false, true, false, true)
    }
  }

  "A menu under a still pointer" should {
    "keep the focus where the keys put it as an entry slides under the pointer, and give it to one moved onto" in {
      val menu = fx {
        ui.children.clear()
        Menu.at(100.0, 100.0, List(MenuItem("One"), MenuItem("Two"), MenuItem("Three")))
      }
      try {
        val rows = fx(menu.rows)
        // the pointer moved onto the first entry and resting there, the keys' focus on the first
        mouse(rows.head, MouseEvent.MOUSE_ENTERED, 300.0, 300.0)
        mouse(rows.head, MouseEvent.MOUSE_MOVED, 300.0, 300.0)
        fx(rows.head.focus())
        eventually(Focus.focused().contains(rows.head)) shouldBe true
        // the second slides under it, still (JavaFX picks again at a pulse): the focus stays
        mouse(rows(1), MouseEvent.MOUSE_ENTERED, 300.0, 300.0)
        fx(Focus.focused()) shouldBe Some(rows.head)
        fx(Pointer.moved) shouldBe true
        // the pointer moved onto the third: it takes the focus
        mouse(rows(2), MouseEvent.MOUSE_ENTERED, 300.0, 340.0)
        eventually(Focus.focused().contains(rows(2))) shouldBe true
      } finally fx {
        while (Modal.showing) Modal.close()
        ui.children.clear()
        Focus.focused @= None
      }
    }
  }
}
