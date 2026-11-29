package everyui.list

import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.theme.Theme
import everyui.{Color, FxSpec, ui}
import reactify.*

/** A rich list's row lit under a mouse and never by a finger, on a desktop with a touch screen (a touch laptop): the
  * list follows a hovering pointer over its rows (`VirtualList.hoverShades`), so no row listens for one, and a finger's
  * tap, which the platform also tells as the pointer coming onto the row, leaves no light; the tap still activates the
  * row. */
class RichRowHoverSpec extends FxSpec {
  private def made(): RichList[String] = {
    val list = new RichList[String](Var(Vector(RichSection("a", "Alpha", Vector("one", "two", "three")))), s => s,
      s => RichLook(s))
    list.size.width @= 320.0
    list.size.height @= 400.0
    list
  }

  private def row(list: RichList[String], key: String): RichRow[String] = {
    val i = (0 until list.list.count).indexWhere(list.list(_).item.contains(key))
    list.list.rowAt(i).get.asInstanceOf[RichRow[String]]
  }

  // the row's ground: lit under a mouse, else clear (nothing here is chosen, live or under a drawn cursor)
  private def lit(list: RichList[String], key: String): Boolean = fx(row(list, key).backgroundColor() != Color.Clear)

  private def point(list: RichList[String], kind: PointerKind, key: String, finger: Boolean): PointerEvent = {
    val r = row(list, key)
    PointerEvent(kind, r.absoluteLeft + 40.0, r.absoluteTop + r.size.height() / 2.0, finger = finger)
  }

  // a mouse resting on the row: moved over the list
  private def mouseOver(list: RichList[String], key: String): Unit =
    fx(list.list.event.pointer.move @= point(list, PointerKind.Move, key, finger = false))

  // a finger's tap on the row as JavaFX and a browser tell it: the pointer onto the row (and the list) as it lands,
  // down, up and the click, every one a finger's
  private def tap(list: RichList[String], key: String): Unit = fx {
    val r = row(list, key)
    r.event.pointer.enter @= point(list, PointerKind.Enter, key, finger = true)
    list.list.event.pointer.move @= point(list, PointerKind.Move, key, finger = true)
    list.list.event.pointer.down @= point(list, PointerKind.Down, key, finger = true)
    list.list.event.pointer.up @= point(list, PointerKind.Up, key, finger = true)
    list.list.event.click @= point(list, PointerKind.Click, key, finger = true)
  }

  private def onScreen[T](list: RichList[String])(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += list
    }
    try test finally fx {
      ui.children.clear()
      list.dispose()
      Focus.focused @= None
      Focus.visible @= false
    }
  }

  "A rich list's row" should {
    "be lit under a mouse, and dark once it leaves" in {
      val list = fx(made())
      onScreen(list) {
        lit(list, "two") shouldBe false
        mouseOver(list, "two")
        lit(list, "two") shouldBe true
        fx(row(list, "two").backgroundColor()) shouldBe Theme.control().withAlpha(0.6)
        lit(list, "one") shouldBe false
        mouseOver(list, "three")
        lit(list, "two") shouldBe false
        lit(list, "three") shouldBe true
        fx(list.list.event.pointer.leave @= PointerEvent(PointerKind.Leave, 0.0, 0.0))
        lit(list, "three") shouldBe false
      }
    }
    "be left with no light and no ⋮ by a finger's tap, which still activates it" in {
      val list = fx(made())
      onScreen(list) {
        var heard = Vector.empty[String]
        fx {
          list.menu @= ((_: String) => List(everyui.menu.MenuItem("Rename")))
          list.activated.attach(t => heard = heard :+ t)
        }
        tap(list, "two")
        heard shouldBe Vector("two")
        fx(list.selected()) shouldBe Some("two")
        tap(list, "three")
        heard shouldBe Vector("two", "three")
        fx(list.selected()) shouldBe Some("three")
        // the row tapped first, chosen no longer: as it was before it was touched, its ⋮ hidden as on every row the
        // pointer is not on (a finger holds a row for its menu)
        lit(list, "two") shouldBe false
        fx(row(list, "two").more.visible()) shouldBe false
        fx(row(list, "three").more.visible()) shouldBe false
        // and a mouse brings both
        mouseOver(list, "two")
        lit(list, "two") shouldBe true
        fx(row(list, "two").more.visible()) shouldBe true
      }
    }
    "lose the mouse's light as a finger is put down" in {
      val list = fx(made())
      onScreen(list) {
        mouseOver(list, "one")
        lit(list, "one") shouldBe true
        fx(list.list.event.pointer.down @= point(list, PointerKind.Down, "three", finger = true))
        lit(list, "one") shouldBe false
        // and lit again as the mouse moves
        mouseOver(list, "one")
        lit(list, "one") shouldBe true
      }
    }
  }
}
