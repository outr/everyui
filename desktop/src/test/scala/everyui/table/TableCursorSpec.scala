package everyui.table

import everyui.Color
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import reactify.*

/** A virtual table's row under the cursor, not chosen, lit only where the focus is drawn (the keys moving it, as Matt's
  * rulings of 2026-10-21 and 2026-11-29 have it), as a list's row is. */
class TableCursorSpec extends FxSpec {
  private val items: Var[Vector[String]] = Var(Vector("a", "b", "c", "d"))

  private def table(): VirtualTable[String] = new VirtualTable[String](items, identity, identity,
    Vector(GridColumn.text[String]("name", "Name", 200.0)(identity)))

  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def ground(t: VirtualTable[String], i: Int): Color = fx(t.list.rowAt(i).get.backgroundColor())

  private def onScreen[T](t: VirtualTable[String])(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += t
      t.size.width @= 400.0
      t.size.height @= 300.0
    }
    try test finally fx {
      ui.children.clear()
      Focus.focused @= None
    }
  }

  "A virtual table's cursor" should {
    "draw its row unlit when a click focuses the table, and lit once the keys move it" in {
      val t = fx(table())
      onScreen(t) {
        fx {
          Focus.pointerDown(PointerEvent(PointerKind.Down, 3.0, 3.0))
          Focus.pointerUp()
          t.list.focus()
        }
        fx(t.list.current()) shouldBe Some("a")
        fx(t.list.selection.keys()) shouldBe Set.empty
        ground(t, 0) shouldBe Color.Clear
        press("ArrowDown")
        fx(t.list.current()) shouldBe Some("b")
        // chosen by the keys, and the cursor drawn
        ground(t, 1) should not be Color.Clear
        // a row taken out of the selection, the cursor on it: drawn under the cursor only while the focus is
        fx(t.list.selection.keys @= Set.empty)
        ground(t, 1) should not be Color.Clear
        fx {
          Focus.pointerDown(PointerEvent(PointerKind.Down, 5.0, 5.0))
          Focus.pointerUp()
        }
        ground(t, 1) shouldBe Color.Clear
      }
    }
  }
}
