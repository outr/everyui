package everyui.table

import everyui.component.{Component, Container, ScrollContainer}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import reactify.*

/** A table's row washed under a mouse and never by a finger, on a desktop with a touch screen (a touch laptop): a
  * virtual table's list and a data table's grid follow a hovering pointer over their rows, so no row listens for one,
  * and a finger's tap, which the platform also tells as the pointer coming onto the row, leaves no wash; the tap still
  * chooses the row, or opens it where the rows open. */
class TableHoverSpec extends FxSpec {
  private def onScreen[T](view: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += view
      view.size.width @= 500.0
      view.size.height @= 300.0
    }
    try test finally fx {
      ui.children.clear()
      Focus.focused @= None
    }
  }

  // ---- a virtual table ----

  private val items: Var[Vector[String]] = Var(Vector("a", "b", "c", "d"))

  private def table(): VirtualTable[String] = new VirtualTable[String](items, identity, identity,
    Vector(GridColumn.text[String]("name", "Name", 200.0)(identity)))

  private def tableRow(t: VirtualTable[String], key: String): TableRow[String] =
    t.list.rowAt(t.list.indexOf(key)).get.asInstanceOf[TableRow[String]]

  // whether the row's wash (`hoverColor`) shows
  private def washed(t: VirtualTable[String], key: String): Boolean = fx {
    val r = tableRow(t, key)
    r.children().exists(c => c.visible() && c.backgroundColor() == t.hoverColor())
  }

  private def at(t: VirtualTable[String], kind: PointerKind, key: String, finger: Boolean): PointerEvent = {
    val r = tableRow(t, key)
    PointerEvent(kind, r.absoluteLeft + 20.0, r.absoluteTop + r.size.height() / 2.0, finger = finger)
  }

  private def mouseOver(t: VirtualTable[String], key: String): Unit =
    fx(t.list.event.pointer.move @= at(t, PointerKind.Move, key, finger = false))

  // a finger's tap as JavaFX and a browser tell it: the pointer onto the row as it lands, down, up and the click
  private def tap(t: VirtualTable[String], key: String): Unit = fx {
    tableRow(t, key).event.pointer.enter @= at(t, PointerKind.Enter, key, finger = true)
    t.list.event.pointer.move @= at(t, PointerKind.Move, key, finger = true)
    t.list.event.pointer.down @= at(t, PointerKind.Down, key, finger = true)
    t.list.event.pointer.up @= at(t, PointerKind.Up, key, finger = true)
    t.list.event.click @= at(t, PointerKind.Click, key, finger = true)
  }

  "A virtual table's row" should {
    "be washed under a mouse, and not once it leaves" in {
      val t = fx(table())
      onScreen(t) {
        washed(t, "b") shouldBe false
        mouseOver(t, "b")
        washed(t, "b") shouldBe true
        washed(t, "a") shouldBe false
        mouseOver(t, "c")
        washed(t, "b") shouldBe false
        washed(t, "c") shouldBe true
        fx(t.list.event.pointer.leave @= PointerEvent(PointerKind.Leave, 0.0, 0.0))
        washed(t, "c") shouldBe false
      }
    }
    "be left unwashed by a finger's tap, which still chooses it" in {
      val t = fx(table())
      onScreen(t) {
        tap(t, "b")
        fx(t.list.selection.keys()) should contain("b")
        washed(t, "b") shouldBe false
        tap(t, "c")
        fx(t.list.selection.keys()) should contain("c")
        washed(t, "c") shouldBe false
        washed(t, "b") shouldBe false
        // a mouse's wash goes as a finger is put down, and comes back as the mouse moves
        mouseOver(t, "d")
        washed(t, "d") shouldBe true
        fx(t.list.event.pointer.down @= at(t, PointerKind.Down, "a", finger = true))
        washed(t, "d") shouldBe false
        mouseOver(t, "d")
        washed(t, "d") shouldBe true
      }
    }
  }

  // ---- a data table whose rows open ----

  private val columns = Vector(DataColumn("Persona"), DataColumn("Conversations"))
  private val rows = Vector(Vector("Grace", "1,204"), Vector("ada", "87"), Vector("Alan", "12,000"))

  private def grid(t: DataTable): Container = t.children().collectFirst { case s: ScrollContainer => s }.get
    .content.children().head.asInstanceOf[Container]
  private def body(t: DataTable): Container = grid(t).children().collectFirst { case s: ScrollContainer => s }.get
    .content.children().head.asInstanceOf[Container]
  private def dataRow(t: DataTable, name: String): DataRow =
    body(t).children().collectFirst { case r: DataRow if r.content.head.text == name => r }.get

  private def on(t: DataTable, kind: PointerKind, name: String, finger: Boolean): PointerEvent = {
    val r = dataRow(t, name)
    PointerEvent(kind, r.absoluteLeft + 2.0, r.absoluteTop + 2.0, finger = finger)
  }

  private def tap(t: DataTable, name: String): Unit = fx {
    dataRow(t, name).event.pointer.enter @= on(t, PointerKind.Enter, name, finger = true)
    grid(t).event.pointer.move @= on(t, PointerKind.Move, name, finger = true)
    grid(t).event.pointer.down @= on(t, PointerKind.Down, name, finger = true)
    grid(t).event.pointer.up @= on(t, PointerKind.Up, name, finger = true)
    grid(t).event.click @= on(t, PointerKind.Click, name, finger = true)
  }

  "A data table's row that opens" should {
    "be washed under a mouse, the open one more, and neither by a finger's tap, which still opens it" in {
      var heard = Vector.empty[Int]
      val t = fx {
        val t = DataTable(columns, rows)
        t.onOpen @= Some((i: Int) => heard = heard :+ i)
        t
      }
      onScreen(t) {
        eventually(body(t).children().count(_.isInstanceOf[DataRow]) == 3 &&
          dataRow(t, "Alan").size.height() > 0.0) shouldBe true
        val rest = fx(dataRow(t, "Grace").backgroundColor())
        val adaRest = fx(dataRow(t, "ada").backgroundColor())
        fx(grid(t).event.pointer.move @= on(t, PointerKind.Move, "Grace", finger = false))
        fx(dataRow(t, "Grace").backgroundColor()) shouldBe Theme.controlLit()
        fx(grid(t).event.pointer.leave @= PointerEvent(PointerKind.Leave, 0.0, 0.0))
        fx(dataRow(t, "Grace").backgroundColor()) shouldBe rest
        // a finger's tap opens the row, which is washed as the open one, not as the one under a pointer
        tap(t, "ada")
        heard shouldBe Vector(1)
        fx(dataRow(t, "ada").backgroundColor()) shouldBe DataRow.openFill(false)
        tap(t, "Grace")
        heard shouldBe Vector(1, 0)
        fx(dataRow(t, "Grace").backgroundColor()) shouldBe DataRow.openFill(false)
        fx(dataRow(t, "ada").backgroundColor()) shouldBe adaRest
        // the mouse over the open row washes it a little more
        fx(grid(t).event.pointer.move @= on(t, PointerKind.Move, "Grace", finger = false))
        fx(dataRow(t, "Grace").backgroundColor()) shouldBe DataRow.openFill(true)
      }
    }
  }
}
