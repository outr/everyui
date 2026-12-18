package everyui.menu

import everyui.component.*
import everyui.event.Pointer
import everyui.focus.Focus
import everyui.memory.ThemeReactions
import everyui.render.Nodes
import everyui.{FxSpec, ui}

/** A menu that is up follows its entries (`Menu.items`) as a change, not a new menu: an update that changes nothing
  * changes no row and leaves no reaction more; a changed entry keeps its row; one more keeps the scroll and the focus;
  * one gone hands the focus to the nearest; an open submenu stays open; and the menu grows and shrinks where it was
  * put. Voidcraft's bell inbox, open while what it lists changes. */
class MenuItemsLiveSpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  /** A button near the head of the screen to drop menus from, focused, the keys (not a pointer) used last; all taken
    * away after. */
  private def onScreen[T](test: Component => T): T = {
    val button = fx {
      ui.children.clear()
      Pointer.usedAt = -1.0e9
      val b = new Component(Nodes.container())
      b.focusable @= true
      b.size.width @= 80.0
      b.size.height @= 30.0
      b.position.left @= 200.0
      b.position.top @= 20.0
      ui.children += b
      b.focus()
      b
    }
    try test(button) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  private def entry(n: Int): MenuItem =
    MenuItem("Entry " + n.toString, () => (), detail = "What entry " + n.toString + " is", key = Some("e" + n.toString))
  private def entries(ns: Seq[Int]): List[MenuItem] = ns.toList.map(entry)

  // everything in `c`, itself first
  private def all(c: Component): List[Component] = c :: c.childComponents.toList.flatMap(all)

  private def focusedRow: Option[MenuRow] = fx(Focus.focused().collect { case r: MenuRow => r })

  "A menu given its entries again" should {
    "change no row, and hold no reaction more, where they are drawn as before" in onScreen { button =>
      var chose = ""
      val menu = fx(Menu.below(button, entries(1 to 8) ++ List(MenuItem.separator,
        MenuItem("Settings", () => chose = "old"))))
      fx(menu.rows(2).focus())
      val before = fx(menu.rows.map(r => all(r)))
      val focused = focusedRow
      val (reactions, own) = fx((ThemeReactions.count(), menu.items.reactions().size))
      // the same entries made again, with new actions
      fx(menu.items @= entries(1 to 8).map(_.copy(action = () => ())) ++ List(MenuItem.separator,
        MenuItem("Settings", () => chose = "new")))
      val after = fx(menu.rows.map(r => all(r)))
      after.length shouldBe before.length
      after.zip(before).forall { case (a, b) => a.length == b.length && a.zip(b).forall(p => p._1 eq p._2) } shouldBe true
      fx((ThemeReactions.count(), menu.items.reactions().size)) shouldBe (reactions, own)
      focusedRow.exists(r => focused.exists(_ eq r)) shouldBe true
      // the new action taken quietly
      fx(menu.rows.last.chosen @= (()))
      chose shouldBe "new"
    }
    "keep a changed entry's row, drawing what changed in it" in onScreen { button =>
      val menu = fx(Menu.below(button, List(MenuItem("Alpha", key = Some("a")), MenuItem("Beta", key = Some("b")),
        MenuItem("Gamma", key = Some("c")))))
      val rows = fx(menu.rows)
      fx(menu.items @= List(MenuItem("Alpha", key = Some("a")),
        MenuItem("Beta, renamed", key = Some("b"), detail = "Now with a line under it", enabled = false),
        MenuItem("Gamma", key = Some("c"))))
      fx(menu.rows).zip(rows).forall(p => p._1 eq p._2) shouldBe true
      val words = fx(all(menu.rows(1)).collect { case t: TextView => t.content() })
      words should contain ("Beta, renamed")
      words should contain ("Now with a line under it")
      fx(menu.rows(1).item.enabled) shouldBe false
      fx(menu.choosable.map(_.item.label)) shouldBe List("Alpha", "Gamma")
    }
    "keep the scroll and the focus as an entry comes" in onScreen { button =>
      val menu = fx(Menu.below(button, entries(1 to 60)))
      fx(menu.rows(39).focus())
      eventually(menu.scrolled() > 0.0) shouldBe true
      val (scroll, focused, rows) = fx((menu.scrolled(), Focus.focused(), menu.rows))
      fx(menu.items @= entries(1 to 2) ++ List(entry(100)) ++ entries(3 to 60))
      fx(menu.scrolled()) shouldBe (scroll +- 0.5)
      fx(Focus.focused()) shouldBe focused
      fx(menu.rows.length) shouldBe 61
      fx(menu.rows(2).item.label) shouldBe "Entry 100"
      // every row there before is the very one
      fx(menu.rows.patch(2, Nil, 1)).zip(rows).forall(p => p._1 eq p._2) shouldBe true
    }
    "let the rows of entries gone go, bindings and all" in onScreen { button =>
      val menu = fx(Menu.below(button, entries(1 to 6)))
      // (once first, for what is made once)
      fx(menu.items @= entries(1 to 7))
      fx(menu.items @= entries(1 to 6))
      val reactions = fx(ThemeReactions.count())
      fx(menu.items @= entries(1 to 9))
      fx(ThemeReactions.count()) should be > reactions
      fx(menu.items @= entries(1 to 6))
      fx(ThemeReactions.count()) shouldBe reactions
    }
    "hand the focus to the nearest entry left as its own goes" in onScreen { button =>
      val menu = fx(Menu.below(button, entries(1 to 5)))
      val rows = fx(menu.rows)
      fx(rows(2).focus())
      fx(menu.items @= entries(List(1, 2, 4, 5)))
      focusedRow.exists(_ eq rows(3)) shouldBe true
      // the last gone, the one before it
      fx(rows(4).focus())
      fx(menu.items @= entries(List(1, 2, 4)))
      focusedRow.exists(_ eq rows(3)) shouldBe true
      // and the keys go on from there (focused by the app, nothing is lit where a pointer is used: the first arrow lights
      // the entry, the next moves on, as MenuSpec holds)
      press("ArrowUp")
      focusedRow.exists(_ eq rows(3)) shouldBe true
      press("ArrowUp")
      focusedRow.exists(_ eq rows(1)) shouldBe true
    }
    "keep an open submenu open, following its own entries, and close it with its entry" in onScreen { button =>
      def more(n: Int): MenuItem =
        MenuItem.sub("More", (1 to n).toList.map(i => MenuItem("Sub " + i.toString))).copy(key = Some("more"))
      val menu = fx(Menu.below(button, List(MenuItem("First", key = Some("first")), more(2))))
      fx(menu.rows(1).focus())
      press("ArrowRight")
      eventually(menu.submenu.nonEmpty) shouldBe true
      val sub = fx(menu.submenu.get)
      fx(menu.items @= List(MenuItem("Zeroth", key = Some("zero")), MenuItem("First", key = Some("first")), more(3)))
      fx(menu.submenu.exists(_ eq sub)) shouldBe true
      fx(Modal.top) shouldBe Some(sub)
      fx(sub.rows.map(_.item.label)) shouldBe List("Sub 1", "Sub 2", "Sub 3")
      // level with its entry, which moved down a row
      fx(sub.position.top()) shouldBe (Menu.fit(menu.rows(2).absoluteTop - Menu.defaults.look().inset,
        sub.size.height(), sub.window.root) +- 0.5)
      fx(menu.items @= List(MenuItem("Zeroth", key = Some("zero")), MenuItem("First", key = Some("first"))))
      fx(menu.submenu) shouldBe None
      fx(Modal.top) shouldBe Some(menu)
    }
    "grow and shrink under its anchor" in onScreen { button =>
      val menu = fx(Menu.below(button, entries(1 to 3)))
      val (top, left, height, width) = fx((menu.position.top(), menu.position.left(), menu.size.height(),
        menu.size.width()))
      fx(menu.items @= entries(1 to 6) ++ List(MenuItem("An entry with a label a good deal longer than the others are")))
      val (top2, left2, height2, width2) = fx((menu.position.top(), menu.position.left(), menu.size.height(),
        menu.size.width()))
      top2 shouldBe (top +- 0.5)
      left2 shouldBe (left +- 0.5)
      height2 should be > height
      width2 should be > width
      fx(menu.items @= entries(1 to 2))
      val (top3, height3, width3) = fx((menu.position.top(), menu.size.height(), menu.size.width()))
      top3 shouldBe (top +- 0.5)
      height3 should be < height
      width3 shouldBe (width +- 0.5)
    }
  }
}
