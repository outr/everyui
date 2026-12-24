package everyui.menu

import everyui.component.{Component, Modal}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.render.{Host, Nodes}
import everyui.{FxSpec, ui}
import javafx.scene.AccessibleAttribute

/** An entry whose submenu is open stays lit, and says it is expanded, until the submenu closes (0.1.110, seen by Matt on
  * the desktop: the submenu's sheet covers the menu it opened from, so the entry lost the pointer and the focus, and
  * its light with them). By the mouse, a click, the keys and a remote, at each level, and never two entries of one menu
  * lit at once. */
class MenuOpenEntrySpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  // a press of the pointer, as a click opening a menu begins: the keys no longer move the focus, so it is not drawn
  private var presses = 0
  private def pressed(): Unit = fx {
    presses += 1
    Focus.pointerDown(PointerEvent(PointerKind.Down, 1.0 + presses, 1.0))
    Focus.pointerUp()
  }

  /** A focusable card on the screen, focused, to drop menus from; all taken away after. */
  private def onScreen[T](test: Component => T): T = {
    val card = fx {
      ui.children.clear()
      Menu.hoverDelay @= 0.05
      val c = new Component(Nodes.container())
      c.focusable @= true
      c.size.width @= 100.0
      c.size.height @= 40.0
      c.position.left @= 50.0
      c.position.top @= 50.0
      ui.children += c
      c.focus()
      c
    }
    try test(card) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      Menu.hoverDelay @= 0.3
    }
  }

  private val more: MenuItem = MenuItem.sub("More", List(MenuItem("Path"), MenuItem.sub("Deep", List(MenuItem("Deepest")))))
  private val entries: List[MenuItem] =
    List(MenuItem("Open"), more, MenuItem.sub("Share", List(MenuItem("Mail"))), MenuItem("Close"))

  // the rows' grounds: lit, half (the current choice) or clear
  private def grounds(menu: Menu): List[String] = fx(menu.rows.map { r =>
    val c = r.backgroundColor()
    if (c == MenuRow.fill(focused = true, active = false)) "lit"
    else if (c == MenuRow.fill(focused = false, active = true)) "half"
    else if (c == MenuRow.fill(focused = false, active = false)) "clear"
    else "other"
  })

  // whether each row says its submenu is open, None for one with none
  private def expanded(menu: Menu): List[Option[Boolean]] = fx(menu.rows.map(_.semantics().expanded))
  private val noneOpen: List[Option[Boolean]] = List(None, Some(false), Some(false), None)
  private val moreOpen: List[Option[Boolean]] = List(None, Some(true), Some(false), None)

  private def enter(row: MenuRow): Unit = fx(row.event.pointer.enter @= PointerEvent(PointerKind.Enter, 0.0, 0.0))
  private def leave(row: MenuRow): Unit = fx(row.event.pointer.leave @= PointerEvent(PointerKind.Leave, 0.0, 0.0))
  private def click(row: MenuRow): Unit = fx {
    row.focus()
    row.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0)
  }

  /** The mouse resting on entry `i` of `menu` until its submenu opens, whose sheet then takes the pointer from it. */
  private def hovered(menu: Menu, i: Int): Menu = {
    val row = fx(menu.rows(i))
    enter(row)
    eventually(menu.submenu.nonEmpty) shouldBe true
    leave(row)
    fx(menu.submenu.get)
  }

  /** The mouse moved over the sheet of `sub`, on top, to the middle of `row`, in whichever menu it is. */
  private def moved(sub: Menu, row: MenuRow): Unit = fx {
    sub.parent().get.event.pointer.move @=
      PointerEvent(PointerKind.Move, row.absoluteLeft + 20.0, row.absoluteTop + row.size.height() / 2.0)
  }

  "An entry whose submenu is open" should {
    "stay lit where the mouse opened it, without going out as it opens, also with the mouse in the submenu" in onScreen {
      card =>
        pressed()
        val menu = fx(Menu.below(card, entries))
        val row = fx(menu.rows(1))
        // (looked at in the turn it is lit, before its submenu can open)
        fx {
          enter(row)
          (grounds(menu), expanded(menu))
        } shouldBe (List("clear", "lit", "clear", "clear"), noneOpen)
        var out = 0
        fx(row.backgroundColor.attach(c => if (c != MenuRow.fill(focused = true, active = false)) out += 1))
        val sub = hovered(menu, 1)
        grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
        expanded(menu) shouldBe moreOpen
        moved(sub, fx(sub.rows.head))
        enter(fx(sub.rows.head))
        grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
        grounds(sub) shouldBe List("lit", "clear")
        out shouldBe 0
    }
    "be lit where a click opened it, and go out as the submenu closes, the focus back on it out of sight" in onScreen {
      card =>
        pressed()
        val menu = fx(Menu.below(card, entries))
        grounds(menu) shouldBe List("clear", "clear", "clear", "clear")
        click(fx(menu.rows(1)))
        val sub = fx(menu.submenu.get)
        grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
        grounds(sub) shouldBe List("clear", "clear")
        fx(Modal.remove(sub))
        fx(menu.submenu) shouldBe None
        grounds(menu) shouldBe List("clear", "clear", "clear", "clear")
        expanded(menu) shouldBe noneOpen
        fx(Focus.focused()) shouldBe fx(Some(menu.rows(1)))
    }
    "be lit at each level where the keys opened them, and lit by the focus as each closes" in onScreen { card =>
      fx(Focus.visible @= true)
      val menu = fx(Menu.below(card, entries))
      press("ArrowDown")
      press("ArrowRight")
      val sub = fx(menu.submenu.get)
      press("ArrowDown")
      press("ArrowRight")
      val deep = fx(sub.submenu.get)
      grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
      grounds(sub) shouldBe List("clear", "lit")
      grounds(deep) shouldBe List("lit")
      expanded(menu) shouldBe moreOpen
      expanded(sub) shouldBe List(None, Some(true))
      press("ArrowLeft")
      fx(sub.submenu) shouldBe None
      grounds(sub) shouldBe List("clear", "lit")
      expanded(sub) shouldBe List(None, Some(false))
      grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
      expanded(menu) shouldBe moreOpen
      // Escape closes it as Left does, and the light then goes with the focus
      press("Escape")
      fx(menu.submenu) shouldBe None
      expanded(menu) shouldBe noneOpen
      grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
      press("ArrowDown")
      grounds(menu) shouldBe List("clear", "clear", "lit", "clear")
    }
    "hand its light to the entry the mouse goes to, one with a submenu or a plain one, from any level" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, entries))
      val sub = hovered(menu, 1)
      moved(sub, fx(menu.rows(2)))
      grounds(menu) shouldBe List("clear", "clear", "lit", "clear")
      eventually(menu.submenu.exists(_.rows.head.item.label == "Mail")) shouldBe true
      grounds(menu) shouldBe List("clear", "clear", "lit", "clear")
      expanded(menu) shouldBe List(None, Some(false), Some(true), None)
      moved(fx(menu.submenu.get), fx(menu.rows(3)))
      fx(menu.submenu) shouldBe None
      grounds(menu) shouldBe List("clear", "clear", "clear", "lit")
      expanded(menu) shouldBe noneOpen
      // two levels deep by the mouse, and from there straight to a plain entry of the first menu
      val again = hovered(menu, 1)
      val deep = hovered(again, 1)
      grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
      grounds(again) shouldBe List("clear", "lit")
      moved(deep, fx(menu.rows.head))
      fx(Modal.top) shouldBe Some(menu)
      grounds(menu) shouldBe List("lit", "clear", "clear", "clear")
      expanded(menu) shouldBe noneOpen
    }
    "be lit rather than half lit where it is the current choice, and half lit again after" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, List(MenuItem("Open"), more.copy(active = true))))
      grounds(menu) shouldBe List("clear", "half")
      click(fx(menu.rows(1)))
      grounds(menu) shouldBe List("clear", "lit")
      fx(Modal.remove(menu.submenu.get))
      grounds(menu) shouldBe List("clear", "half")
    }
    "stay lit as the menu's entries change, its row made again, and go out as it no longer has a submenu" in onScreen {
      card =>
        pressed()
        val keyed = more.copy(key = Some("more"))
        val menu = fx(Menu.below(card, List(MenuItem("Open"), keyed)))
        val row = fx(menu.rows(1))
        click(row)
        // (a tip where it had none makes its row again: MenuRow.sameShape)
        fx(menu.items @= List(MenuItem("New"), MenuItem("Open"), keyed.copy(tooltip = "What more there is")))
        fx(menu.rows(2) eq row) shouldBe false
        fx(menu.submenu.nonEmpty) shouldBe true
        grounds(menu) shouldBe List("clear", "clear", "lit")
        expanded(menu) shouldBe List(None, None, Some(true))
        fx(menu.items @= List(MenuItem("New"), MenuItem("Open"), MenuItem("More", key = Some("more"))))
        fx(menu.submenu) shouldBe None
        grounds(menu) shouldBe List("clear", "clear", "clear")
        expanded(menu) shouldBe List(None, None, None)
    }
    "leave nothing open once an entry of the submenu is chosen" in onScreen { card =>
      fx(Focus.visible @= true)
      val menu = fx(Menu.below(card, entries))
      press("ArrowDown")
      press("ArrowRight")
      press("Enter")
      fx(Modal.showing) shouldBe false
      fx(menu.submenu) shouldBe None
    }
    "be lit on a television too" in onScreen { card =>
      val was = fx(Host.args)
      fx(Host.args = was + ("remote" -> "true"))
      try {
        val menu = fx(Menu.show(entries))
        press("ArrowDown")
        press("Enter")
        grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
        grounds(fx(menu.submenu.get)) shouldBe List("lit", "clear")
        press("ArrowLeft")
        grounds(menu) shouldBe List("clear", "lit", "clear", "clear")
        expanded(menu) shouldBe noneOpen
      } finally fx {
        while (Modal.showing) Modal.close()
        Host.args = was
      }
    }
    "be answered to JavaFX's screen readers as expanded while it is" in onScreen { card =>
      pressed()
      val menu = fx(Menu.below(card, entries))
      def answered: AnyRef = fx(menu.rows(1).node.fx.queryAccessibleAttribute(AccessibleAttribute.EXPANDED))
      answered shouldBe java.lang.Boolean.FALSE
      click(fx(menu.rows(1)))
      answered shouldBe java.lang.Boolean.TRUE
      fx(Modal.remove(menu.submenu.get))
      answered shouldBe java.lang.Boolean.FALSE
    }
  }
}
