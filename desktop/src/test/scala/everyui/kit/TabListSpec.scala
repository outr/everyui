package everyui.kit

import everyui.chat.Participant
import everyui.component.{Container, Modal, ScrollContainer}
import everyui.component.types.Semantics
import everyui.event.{Pointer, PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.menu.{MenuItem, MenuPicture, MenuRow}
import everyui.{FxSpec, ui}
import reactify.*

/** The "▾" listing a tab bar's tabs (0.1.100, Voidcraft's ask: a tab out of sight was found only by scrolling): there
  * only while the tabs overflow by default, coming and going as the bar is resized, or never or always as the app says;
  * at the bar's end after the "+" and before the app's own; its list every tab in the strip's order with its icon or
  * face, its label and its marks, the one shown active and those out of view set apart; an entry chosen shows its tab,
  * scrolled into view, and the app's own entries; its keys (on and back along the strip, Enter, Space and Down to open,
  * the arrows through it, Escape back to it); and a `TabGroups`' groups each with their own, entries the app's way. */
class TabListSpec extends FxSpec {
  // a key press, with no pointer used just now (Menu.below gives the focus back to what had it before a press made by
  // a pointer)
  private def press(key: String): Unit = fx {
    Pointer.usedAt = -1.0e9
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def focusedLabel: Option[String] = fx(Focus.focused().collect { case r: MenuRow => r.item.label })

  private def clean(): Unit = fx {
    while (Modal.showing) Modal.close()
    ui.children.clear()
    Focus.focused @= None
  }

  /** A bar as wide as `width` says, of `n` closable tabs, the first shown, on the screen. */
  private def barOf(width: Var[Double], n: Int, current: Var[String] = Var("t0")): TabBar = fx {
    ui.children.clear()
    Focus.focused @= None
    val bar = new TabBar(current, width(), showOnFocus = false)
    (0 until n).foreach(i => bar.add("t" + i.toString, "Tab number " + i.toString, closable = true))
    bar.position.left @= 100.0
    bar.position.top @= 50.0
    ui.children += bar
    bar
  }

  private def scrollOf(bar: TabBar): ScrollContainer =
    bar.childComponents.collectFirst { case s: ScrollContainer => s }.get

  private def whole(bar: TabBar, key: String): Boolean = {
    val t = bar(key).get
    val s = scrollOf(bar)
    t.absoluteLeft >= s.absoluteLeft - 0.5 && t.absoluteLeft + t.size.width() <= s.absoluteLeft + s.size.width() + 0.5
  }

  // the list's entries that are tabs, by their labels (the rules between them left out)
  private def labels(items: List[MenuItem]): List[String] = items.filterNot(_.separator).map(_.label)

  "A tab bar's list of its tabs" should {
    "come only while the tabs overflow, at the bar's end, and go as the bar widens again" in {
      val width = Var(1000.0)
      val bar = barOf(width, 5)
      try {
        fx(bar.overflowList()) shouldBe TabOverflow.WhileOverflowing
        fx(bar.listButton) shouldBe None
        fx(scrollOf(bar).size.width()) shouldBe 1000.0
        // narrowed to a phone's width: there, at the end, the strip short of it and the divider before it
        fx(width @= 390.0)
        eventually(bar.listButton.nonEmpty) shouldBe true
        val list = fx(bar.listButton.get)
        eventually(list.absoluteLeft == 100.0 + 390.0 - TabAdd.width) shouldBe true
        fx(list.absoluteTop) shouldBe fx(bar.absoluteTop)
        fx(list.size.width()) shouldBe TabAdd.width
        fx(list.size.height()) shouldBe TabBar.height
        fx(scrollOf(bar).size.width()) shouldBe 390.0 - TabAdd.width - TabBar.divider
        // its name, its tooltip, and room for a finger
        fx(list.tooltip()) shouldBe TabBar.listWord
        fx(list.semantics()) shouldBe Semantics.button(TabBar.listWord)
        fx(bar.listLabel @= "All tabs")
        fx(list.tooltip()) shouldBe "All tabs"
        fx(list.focusable()) shouldBe true
        fx(list.tapSlop()) shouldBe true
        // widened again: gone, the strip as wide as the bar
        fx(width @= 1000.0)
        eventually(bar.listButton.isEmpty) shouldBe true
        fx(scrollOf(bar).size.width()) shouldBe 1000.0
        // and back as the bar narrows, the same button
        fx(width @= 390.0)
        eventually(bar.listButton.exists(_ eq list)) shouldBe true
        // as more tabs open on a wide bar, too
        fx(width @= 1000.0)
        eventually(bar.listButton.isEmpty) shouldBe true
        fx((5 until 12).foreach(i => bar.add("t" + i.toString, "Tab number " + i.toString, closable = true)))
        eventually(bar.listButton.nonEmpty) shouldBe true
      }
      finally clean()
    }

    "be there never or always as the app says" in {
      val width = Var(390.0)
      val bar = barOf(width, 12)
      try {
        eventually(bar.listButton.nonEmpty) shouldBe true
        fx(bar.overflowList @= TabOverflow.Never)
        fx(bar.listButton) shouldBe None
        fx(scrollOf(bar).size.width()) shouldBe 390.0
        fx(bar.openList())
        fx(Modal.showing) shouldBe false
        fx(width @= 1000.0)
        fx(bar.overflowList @= TabOverflow.Always)
        fx((1 until 12).foreach(i => bar.remove("t" + i.toString)))
        fx(bar.listButton.nonEmpty) shouldBe true
        val t = fx(bar.tabs().head)
        eventually(bar.listButton.get.absoluteLeft == t.absoluteLeft + t.size.width() + TabBar.divider) shouldBe true
      }
      finally clean()
    }

    "sit after the \"+\" and before the app's own, reached along the strip by the arrows, and Tab" in {
      val width = Var(390.0)
      val bar = barOf(width, 12)
      try {
        val pin = fx(new Container {
          size.width @= 30.0
          size.height @= 30.0
          focusable @= true
        })
        fx {
          bar.addMenu @= Some(() => List(MenuItem("New")))
          bar.trailing @= List(pin)
        }
        eventually(bar.listButton.nonEmpty) shouldBe true
        val (plus, list) = fx((bar.addButton.get, bar.listButton.get))
        eventually(pin.absoluteLeft == 100.0 + 390.0 - 30.0) shouldBe true
        fx(list.absoluteLeft) shouldBe 100.0 + 390.0 - 30.0 - TabAdd.width
        fx(plus.absoluteLeft) shouldBe 100.0 + 390.0 - 30.0 - 2.0 * TabAdd.width
        fx(scrollOf(bar).size.width()) shouldBe 390.0 - 30.0 - 2.0 * TabAdd.width - TabBar.divider
        // on from the last tab: the "+", the "▾", the app's own; and back
        fx(bar.tabs().last.focus())
        press("ArrowRight")
        fx(Focus.focused()) shouldBe Some(plus)
        press("ArrowRight")
        fx(Focus.focused()) shouldBe Some(list)
        press("ArrowRight")
        fx(Focus.focused()) shouldBe Some(pin)
        fx(list.focus())
        press("ArrowLeft")
        fx(Focus.focused()) shouldBe Some(plus)
        // Tab, in the strip's order
        press("Tab")
        fx(Focus.focused()) shouldBe Some(list)
        // without the "+": on from the last tab to it, and back
        fx(bar.addMenu @= None)
        fx(bar.tabs().last.focus())
        press("ArrowRight")
        fx(Focus.focused()) shouldBe Some(list)
        press("ArrowLeft")
        fx(Focus.focused()) shouldBe Some(fx(bar.tabs().last))
      }
      finally clean()
    }

    "list every tab in the strip's order, with its icon or face, its label and its marks, the one shown active" in {
      val width = Var(390.0)
      val current = Var("t0")
      val bar = barOf(width, 10, current)
      try {
        fx {
          bar("t2").get.marker @= Some(new Container)
          bar("t3").get.marker @= Some(new Container)
          bar("t3").get.markNote @= Some("3")
          bar.add("doc", "Notes", closable = true, lead = TabLead.Icon(MaterialIcon.Description))
          bar.add("ann", "Ann", closable = true, lead = TabLead.Person(Participant("ann", "Ann")))
          bar.add("bo", "Bo", closable = true,
            lead = TabLead.Person(Participant("bo", "Bo", Some("file:///nonexistent/everyui/bo.png"))))
        }
        eventually(bar.listButton.nonEmpty) shouldBe true
        val items = fx(bar.listItems())
        labels(items) shouldBe fx(bar.tabs().map(_.label()))
        def entry(label: String): MenuItem = items.find(_.label == label).get
        entry("Tab number 0").active shouldBe true
        items.filterNot(_.separator).count(_.active) shouldBe 1
        // marks: a dot for a marker, the tab's own words where it gives them, nothing without
        entry("Tab number 2").note shouldBe "●"
        entry("Tab number 3").note shouldBe "3"
        entry("Tab number 4").note shouldBe ""
        // what leads it: the icon, or the face (its picture, its letter on its colour till then)
        entry("Notes").icon shouldBe MaterialIcon.Description
        entry("Ann").picture shouldBe Some(MenuPicture.letter("A", Participant("ann", "Ann").colour))
        entry("Bo").picture shouldBe Some(MenuPicture.image("file:///nonexistent/everyui/bo.png",
          Some(MenuPicture.letter("B", Participant("bo", "Bo").colour))))
        // those out of view set apart: at the start, those in view first, a rule, then the rest
        val first = items.indexWhere(_.separator)
        first should be > 0
        items.take(first).forall(i => fx(bar.inView(bar(i.key.get).get))) shouldBe true
        items.drop(first + 1).filterNot(_.separator).forall(i => !fx(bar.inView(bar(i.key.get).get))) shouldBe true
        // scrolled to the middle: out of view either side of those in it
        fx(scrollOf(bar).scrollTo(500.0))
        fx(bar.listItems().count(_.separator)) shouldBe 2
        // the app's own way
        fx(bar.listEntry @= ((t: TabItem) => TabBar.entryOf(t).copy(detail = "in " + t.key)))
        fx(bar.listItems().filterNot(_.separator).head.detail) shouldBe "in t0"
      }
      finally clean()
    }

    "show the tab chosen, out of view, scrolled into view as a click would, then do the entry's own action" in {
      val width = Var(390.0)
      val current = Var("t0")
      val bar = barOf(width, 12, current)
      try {
        eventually(bar.listButton.nonEmpty) shouldBe true
        fx(whole(bar, "t11")) shouldBe false
        var heard: List[String] = Nil
        fx(bar.listEntry @= ((t: TabItem) => TabBar.entryOf(t).copy(action = () => heard = heard :+ t.key)))
        fx(bar.listItems().find(_.label == "Tab number 11").get.action())
        fx(current()) shouldBe "t11"
        heard shouldBe List("t11")
        eventually(whole(bar, "t11")) shouldBe true
        // one shown already but scrolled out of view is brought back into it
        fx(scrollOf(bar).scrollTo(0.0))
        fx(whole(bar, "t11")) shouldBe false
        fx(bar.listItems().find(_.label == "Tab number 11").get.action())
        eventually(whole(bar, "t11")) shouldBe true
        // through the menu, by a click on the button and one on the entry
        fx(bar.listButton.get.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
        fx(Modal.showing) shouldBe true
        val row = fx(Modal.top.get.asInstanceOf[everyui.menu.Menu].rows.find(_.item.label == "Tab number 1").get)
        fx(row.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))
        eventually(current() == "t1" && !Modal.showing) shouldBe true
        eventually(whole(bar, "t1")) shouldBe true
      }
      finally clean()
    }

    "open by Enter, Space and Down, the shown one focused, move by the arrows, and give the focus back on Escape" in {
      val width = Var(390.0)
      val current = Var("t0")
      val bar = barOf(width, 12, current)
      try {
        eventually(bar.listButton.nonEmpty) shouldBe true
        val list = fx(bar.listButton.get)
        fx(list.focus())
        List("Enter", " ", "ArrowDown").foreach { k =>
          press(k)
          fx(Modal.showing) shouldBe true
          focusedLabel shouldBe Some("Tab number 0")
          press("ArrowDown")
          focusedLabel.nonEmpty shouldBe true
          focusedLabel should not be Some("Tab number 0")
          press("Escape")
          fx(Modal.showing) shouldBe false
          fx(Focus.focused()) shouldBe Some(list)
        }
        // down to the last and chosen with Enter: shown, in view
        press("Enter")
        press("End")
        focusedLabel shouldBe Some("Tab number 11")
        press("Enter")
        eventually(current() == "t11" && !Modal.showing) shouldBe true
        eventually(whole(bar, "t11")) shouldBe true
      }
      finally clean()
    }

    "go with its bar, the focus on it handed to the tab shown as it goes" in {
      val width = Var(390.0)
      val bar = barOf(width, 12)
      try {
        eventually(bar.listButton.nonEmpty) shouldBe true
        val list = fx(bar.listButton.get)
        fx(list.focus())
        fx(width @= 3000.0)
        eventually(bar.listButton.isEmpty) shouldBe true
        fx(Focus.focused()) shouldBe Some(fx(bar("t0").get))
        fx(bar.dispose())
        fx(list.takenApart) shouldBe true
      }
      finally clean()
    }
  }

  "Each group's list of its tabs" should {
    def groupsOf(width: Double): TabGroups[String] = fx {
      ui.children.clear()
      val g = new TabGroups[String](k => k, _ => new Container, k => k)
      disposedAfter(g)
      g.size.width @= width
      g.size.height @= 700.0
      ui.children += g
      g
    }

    "be in every group whose tabs overflow, its entries the app's way, a dirty tab's with its dot" in {
      val g = groupsOf(390.0)
      try {
        fx((0 until 12).foreach(i => g.open("file-" + i.toString)))
        val first = fx(g.groups().head)
        eventually(first.bar.listButton.nonEmpty) shouldBe true
        fx(g.dirty("file-3", on = true))
        fx(first.bar.listItems().find(_.label == "file-3").get.note) shouldBe "●"
        fx(g.listEntry @= ((k: String, m: MenuItem) => m.copy(detail = "the file " + k)))
        fx(first.bar.listItems().filterNot(_.separator).map(_.detail).head) shouldBe "the file file-0"
        // chosen, it shows in its group
        fx(first.bar.listItems().find(_.label == "file-0").get.action())
        fx(first.selected()) shouldBe Some("file-0")
        // turned off for every group
        fx(g.overflowList @= TabOverflow.Never)
        fx(first.bar.listButton) shouldBe None
        fx(g.overflowList @= TabOverflow.Always)
        fx(first.bar.listButton.nonEmpty) shouldBe true
      }
      finally clean()
    }
  }
}
