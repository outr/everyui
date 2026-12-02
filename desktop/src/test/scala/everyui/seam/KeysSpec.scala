package everyui.seam

import everyui.async.Task
import everyui.chart.{BarChart, Series}
import everyui.chat.{Composer, DraftQueue}
import everyui.component.*
import everyui.date.{ClockTime, DatePicker, TimePicker}
import everyui.event.{Key, KeyEvent, Keys as KeyNames}
import everyui.focus.Focus
import everyui.graph.GraphView
import everyui.keymap.{Chord, Keymap}
import everyui.kit.TabBar
import everyui.list.{GroupedList, ResultGroup, RichList, VirtualList}
import everyui.log.{LogPanel, LogView}
import everyui.menu.{Menu, MenuItem, MenuRow, SplitButton}
import everyui.picker.FilterPicker
import everyui.render.Nodes
import everyui.rich.{RichDoc, RichTextEditor}
import everyui.split.{SplitHandle, SplitPane, StackedPane, StackedPanes}
import everyui.table.{DataCell, DataColumn, DataTable}
import everyui.tree.{Tree, TreeModel}
import everyui.zoom.ZoomCanvas
import everyui.{FxSpec, ui}
import reactify.*

/** Every kind's keys as commands (`Keys`): each kind's default key works, the app rebinds it for every one of the kind,
  * unbinds it on one alone (its key passing on, the others keeping it), and puts it back; and the order a key is asked
  * in: a layer's keymap, the screen's and the global one before the focused component's keys, those before what it
  * keeps itself and what it is in, nearest first. */
class KeysSpec extends FxSpec {
  private def ev(name: String, shift: Boolean = false, alt: Boolean = false, primary: Boolean = false): KeyEvent = {
    val mac = everyui.render.Platform.commandKey()
    KeyEvent(KeyNames.of(name), name, ctrl = primary && !mac, meta = primary && mac, alt = alt, shift = shift)
  }

  // a press as the focus layer hears it, with its modifiers: whether it was taken
  private def press(name: String, shift: Boolean = false, alt: Boolean = false, primary: Boolean = false): Boolean = fx {
    val mac = everyui.render.Platform.commandKey()
    Focus.handBack(name, ctrl = primary && !mac, meta = primary && mac, alt = alt, shift = shift)
  }

  private def takes(c: Component, e: KeyEvent): Boolean = fx(c.keysFor(e).nonEmpty)

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      Focus.focused @= None
      c.position.left @= 40.0
      c.position.top @= 40.0
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  /** `id` on `keys` (a kind's) with its default `key` taken on `part`, then rebound for every one of the kind to J (the
    * default passing on), then unbound on the one instance `own` (J passing on there too), each put back after. */
  private def rebinds[C](keys: Keys[C], own: Keys[C], id: String, part: () => Component, key: KeyEvent): Unit = {
    takes(part(), key) shouldBe true
    try {
      fx(keys.rebind(id, Chord("J")))
      withClue(id + " rebound: ")(takes(part(), key) shouldBe false)
      withClue(id + " on J: ")(takes(part(), ev("j")) shouldBe true)
      fx(own.unbind(id))
      withClue(id + " unbound here: ")(takes(part(), ev("j")) shouldBe false)
      fx(own.reset(id))
      takes(part(), ev("j")) shouldBe true
    } finally fx(keys.reset(id))
    takes(part(), key) shouldBe true
  }

  private def list(n: Int): VirtualList[String] = {
    val l = VirtualList.text(Var((0 until n).toVector.map("row " + _)), identity[String], identity[String])
    l.size.width @= 300.0
    l.size.height @= 200.0
    l
  }

  "The Key enum" should {
    "name Home, End, Delete and the function keys, and a chord match them by name as before" in {
      KeyNames.of("Home") shouldBe Key.Home
      KeyNames.of("End") shouldBe Key.End
      KeyNames.of("Delete") shouldBe Key.Delete
      KeyNames.of("F2") shouldBe Key.F2
      KeyNames.of("F12") shouldBe Key.F12
      KeyNames.of("F13") shouldBe Key.Other
      KeyNames.of("Fn") shouldBe Key.Other
      Chord("Home").matches(KeyEvent(Key.Other, "Home")) shouldBe true
      Chord("F2").matches(KeyEvent(Key.F2, "F2")) shouldBe true
      Chord.any.matches(KeyEvent(Key.Other, "q", ctrl = true)) shouldBe true
    }
  }

  "A list's keys" should {
    "move the cursor by default, rebound for every list, unbound on one, and back" in {
      val a = fx(list(5))
      onScreen(a) {
        fx(a.focus())
        fx(a.current()) shouldBe Some("row 0")
        press("ArrowDown") shouldBe true
        fx(a.current()) shouldBe Some("row 1")
        rebinds(VirtualList.keys, a.keys, "list.down", () => a, ev("ArrowDown"))
        rebinds(VirtualList.keys, a.keys, "list.extendDown", () => a, ev("ArrowDown", shift = true))
        rebinds(VirtualList.keys, a.keys, "list.last", () => a, ev("End"))
        rebinds(VirtualList.keys, a.keys, "list.menu", () => a, ev("F10", shift = true))
        // the same key the app binds to the list's command on one list alone, beside the default
        fx(a.keys.rebind("list.down", Chord("ArrowDown"), Chord("J")))
        press("j") shouldBe true
        fx(a.current()) shouldBe Some("row 2")
        fx(list(3).keysFor(ev("j"))).isEmpty shouldBe true
      }
    }
    "still take a function in place of the keys, which sees every press first and may hand on to what was there" in {
      val a = fx(list(5))
      onScreen(a) {
        var heard = List.empty[String]
        fx {
          val before = a.keys
          a.keys = (e: KeyEvent) =>
            if (e.name == "q") Some(() => heard = heard :+ "q") else before(e)
        }
        fx(a.focus())
        press("q") shouldBe true
        press("ArrowDown") shouldBe true
        heard shouldBe List("q")
        fx(a.current()) shouldBe Some("row 1")
        // not in a list of shortcuts
        fx(Keymap.listed.map(_.id)) should not contain "legacy"
        fx(Keymap.listed.map(_.id)) should contain("list.down")
      }
    }
    "be asked after the app's shortcuts, and before the keys of what it is in" in {
      val a = fx(list(5))
      var outer = 0
      val box = fx(new Container {
        size.width @= 400.0
        size.height @= 300.0
        children += a
        override def keysFor(e: KeyEvent): Option[() => Unit] =
          if (e.key == Key.ArrowDown || e.name == "F9") Some(() => outer += 1) else None
      })
      onScreen(box) {
        fx(a.focus())
        var global = 0
        fx(Keymap.global.add("spec.down", "Down", Chord("ArrowDown"))(global += 1))
        try {
          press("ArrowDown") shouldBe true
          global shouldBe 1
          fx(a.current()) shouldBe Some("row 0")
          var layered = 0
          val off = fx(Keymap.layer {
            val k = new Keymap
            k.add("spec.layer", "Down", Chord("ArrowDown"))(layered += 1)
            k
          })
          press("ArrowDown") shouldBe true
          (layered, global) shouldBe (1, 1)
          fx(off())
        } finally fx(Keymap.global.remove("spec.down"))
        press("ArrowDown") shouldBe true
        fx(a.current()) shouldBe Some("row 1")
        outer shouldBe 0
        // a key the list does not take (not a letter, which it types to find a row by) goes to what it is in; one it
        // unbinds there too
        press("F9") shouldBe true
        outer shouldBe 1
        fx(a.keys.unbind("list.down"))
        press("ArrowDown") shouldBe true
        outer shouldBe 2
      }
    }
  }

  "A tree's, a rich list's and a grouped list's keys" should {
    "go over a list's, each rebound and unbound as a list's are" in {
      val model = new TreeModel[String](identity)
      val tree = fx {
        val t = new Tree(model, identity[String])
        model.setChildren(None, Vector("a", "b"))
        model.setChildren(Some("a"), Vector("a1"))
        t.size.width @= 300.0
        t.size.height @= 200.0
        t
      }
      onScreen(tree) {
        fx(tree.list.focus())
        fx(tree.current()) shouldBe Some("a")
        press("ArrowRight") shouldBe true
        fx(tree.expanded()) should contain("a")
        rebinds(Tree.keys, tree.keys, "tree.collapse", () => tree.list, ev("ArrowLeft"))
        // a list's under it
        rebinds(VirtualList.keys, tree.keys, "list.down", () => tree.list, ev("ArrowDown"))
      }
      val grouped = fx(new GroupedList[String](Var(Vector(ResultGroup("g", "G", Vector("x", "y")))), identity, identity,
        _ => Nil, _ => "", 28.0))
      onScreen(grouped) {
        fx(grouped.list.focus())
        press("ArrowDown")
        rebinds(GroupedList.keys, grouped.keys, "group.collapse", () => grouped.list, ev("ArrowLeft"))
      }
    }
  }

  "A table's keys" should {
    "move between its cells, rebound for every table and unbound on one" in {
      val t = fx(new DataTable(Vector(DataColumn("Name"), DataColumn("Kind")),
        (0 until 4).toVector.map(i => Vector(DataCell("row " + i), DataCell("k")))))
      onScreen(t) {
        val grid = fx(Focus.candidates(t).find(_.semantics().role == "table").get)
        fx(grid.focus())
        eventually(grid.keysFor(ev("ArrowDown")).nonEmpty) shouldBe true
        press("ArrowDown") shouldBe true
        rebinds(DataTable.keys, t.keys, "table.down", () => grid, ev("ArrowDown"))
        rebinds(DataTable.keys, t.keys, "table.selectAll", () => grid, ev("A", primary = true))
      }
    }
  }

  "A picker's keys" should {
    "move among its matches from its field, and its options' chords be its own keymap's while it is up" in {
      var flipped = 0
      val p = fx(new FilterPicker[String](q => Task.pure(Vector("alpha", "beta", "gamma").filter(_.contains(q))), identity,
        identity, debounce = 0.0))
      fx(p.open())
      try {
        eventually(p.list.count == 3) shouldBe true
        fx(p.field.focus())
        rebinds(FilterPicker.keys, p.keys, "picker.down", () => p.field, ev("ArrowDown"))
        // its keymap is a layer over the screen's and the global one, gone as it closes
        fx(Keymap.layers().size) shouldBe 0
        fx(Modal.keymap(p).foreach(_.add("spec.flip", "Flip", Chord("F", alt = true))(flipped += 1)))
        fx(Keymap.layers().size) shouldBe 1
        press("F", alt = true) shouldBe true
        flipped shouldBe 1
      } finally fx(p.close())
      fx(Keymap.layers()) shouldBe Nil
    }
  }

  "A dialog" should {
    "have a keymap of its own over the screen's while it is the one on top" in {
      var under = 0
      var over = 0
      val a = fx(new Container { focusable @= true; size.width @= 50.0; size.height @= 50.0 })
      val b = fx(new Container { focusable @= true; size.width @= 50.0; size.height @= 50.0 })
      fx {
        Modal.over(a, a)
        Modal.keymap(a).foreach(_.add("spec.go", "Go", Chord("G"))(under += 1))
      }
      try {
        press("g") shouldBe true
        fx(Modal.over(b, b))
        fx(Modal.keymap(b).foreach(_.add("spec.go", "Go", Chord("G"))(over += 1)))
        press("g") shouldBe true
        (under, over) shouldBe (1, 1)
        fx(Modal.remove(b))
        press("g") shouldBe true
        (under, over) shouldBe (2, 1)
      } finally fx(while (Modal.showing) Modal.close())
      fx(Keymap.layers()) shouldBe Nil
    }
  }

  "A menu's keys" should {
    "go to its ends, open a submenu and choose with Space, rebound for every menu and unbound on one" in {
      var chosen = List.empty[String]
      val menu = fx(Menu.at(10.0, 10.0, List(MenuItem("One", () => chosen :+= "one"), MenuItem("Two", () => chosen :+= "two"),
        MenuItem("More", () => (), submenu = List(MenuItem("Deep", () => ()))))))
      try {
        val rows: Vector[MenuRow] = fx(Focus.candidates(menu).collect { case r: MenuRow => r }.toVector)
        fx(rows.head.focus())
        press("End") shouldBe true
        fx(Focus.focused().exists(_ eq rows.last)) shouldBe true
        rebinds(Menu.keys, menu.keys, "menu.first", () => rows.last, ev("Home"))
        rebinds(Menu.keys, menu.keys, "menu.open", () => rows.last, ev("ArrowRight"))
        rebinds(Menu.keys, menu.keys, "menu.choose", () => rows.head, ev(" "))
      } finally fx(while (Modal.showing) Modal.close())
    }
    "on a split button, drop its alternatives on Down, rebound and unbound" in {
      val b = fx(new SplitButton("Go", () => (), List(MenuItem("Other", () => ()))))
      onScreen(b) {
        rebinds(SplitButton.keys, b.keys, "split.openDown", () => b.main, ev("ArrowDown"))
        rebinds(SplitButton.keys, b.keys, "split.open", () => b.more, ev("ContextMenu"))
      }
    }
  }

  "A tab bar's keys" should {
    "go to its ends, move and close a tab, rebound for every bar and unbound on one" in {
      val bar = fx {
        val b = new TabBar(Var("a"), 600.0, showOnFocus = false)
        List("a", "b", "c").foreach(k => b.add(k, k.toUpperCase, closable = true))
        b.addMenu @= Some(() => List(MenuItem("New", () => ())))
        b
      }
      onScreen(bar) {
        val a = fx(bar("a").get)
        rebinds(TabBar.keys, bar.keys, "tabs.last", () => a, ev("End"))
        rebinds(TabBar.keys, bar.keys, "tabs.close", () => a, ev("Delete"))
        rebinds(TabBar.keys, bar.keys, "tabs.moveOn", () => a, ev("ArrowRight", shift = true, alt = true))
        val add = fx(Focus.candidates(bar).collect { case t: everyui.kit.TabAdd => t }.head)
        rebinds(everyui.kit.TabAdd.keys, add.keys, "tabs.add", () => add, ev(" "))
        // Down drops the "+"'s menu only where the keys are a keyboard's
        takes(add, ev("ArrowDown")) shouldBe !everyui.render.Platform.remoteNavigation()
      }
    }
  }

  "A calendar's and a time wheel's keys" should {
    "move the day and turn the wheel, rebound and unbound" in {
      val picker = fx(new DatePicker(Var(Option(everyui.date.CalendarDate(2026, 9, 29))),
        today = everyui.date.CalendarDate(2026, 9, 29)))
      onScreen(picker) {
        fx(picker.calendar.focusBody())
        val day = () => fx(Focus.focused().get)
        rebinds(everyui.date.Calendar.keys, picker.calendar.keys, "calendar.nextDay", day, ev("ArrowRight"))
        rebinds(everyui.date.Calendar.keys, picker.calendar.keys, "calendar.nextYear", day, ev("PageDown", shift = true))
        press("ArrowRight") shouldBe true
        fx(picker.calendar.active()) shouldBe everyui.date.CalendarDate(2026, 9, 30)
      }
      val time = fx(new TimePicker(Var(Option(ClockTime(14, 35))), step = 5))
      onScreen(time) {
        rebinds(everyui.date.TimeWheel.keys, time.minuteWheel.keys, "wheel.down", () => time.minuteWheel, ev("ArrowDown"))
        // a digit is typed, not a command
        fx(time.minuteWheel.keepsEvent(ev("4"))) shouldBe true
      }
    }
  }

  "A composer's and its queue's keys" should {
    "send from the field as `ComposerKeys` rules, rebound for every composer and unbound on one" in {
      var sent = List.empty[String]
      val c = fx(new Composer(d => sent :+= d.text, touch = false))
      onScreen(c) {
        fx(c.field.value @= "hello")
        fx(c.field.focus())
        fx(c.field.editing @= true)
        rebinds(Composer.keys, c.keys, "composer.send", () => c.field, ev("Enter"))
        rebinds(Composer.keys, c.keys, "composer.sendPrimary", () => c.field, ev("Enter", primary = true))
        press("Enter") shouldBe true
        sent shouldBe List("hello")
        // Shift+Enter is the field's new line, as before
        takes(c.field, ev("Enter", shift = true)) shouldBe false
      }
    }
  }

  "A rich editor's keys" should {
    "be its marks', undo's and Tab's, as commands the platform's surface asks" in {
      val e = fx(new RichTextEditor(RichDoc.fromMarkdown("Hello")))
      fx(e.keys.find(ev("B", primary = true), e)).nonEmpty shouldBe true
      fx(e.keys.find(ev("Z", primary = true), e)).nonEmpty shouldBe true
      fx(e.keys.unbind("rich.bold"))
      fx(e.keys.find(ev("B", primary = true), e)) shouldBe None
      fx(RichTextEditor.keys.find(ev("B", primary = true), e)).nonEmpty shouldBe true
    }
  }

  "A chart's, a canvas's and a graph's keys" should {
    "move among the marks, pan and zoom, and go among the nodes, rebound and unbound" in {
      val chart = fx(BarChart(Vector("Mon", "Tue"), Vector(Series("Spend", Vector(4.0, 9.0)))))
      onScreen(chart) {
        eventually(chart.keysFor(ev("ArrowRight")).nonEmpty) shouldBe true
        rebinds(everyui.chart.Chart.keys, chart.keys, "chart.right", () => chart, ev("ArrowRight"))
      }
      val canvas = fx(new ZoomCanvas)
      fx {
        canvas.size.width @= 300.0
        canvas.size.height @= 200.0
      }
      onScreen(canvas) {
        rebinds(ZoomCanvas.keys, canvas.keys, "zoom.in", () => canvas, ev("+"))
        rebinds(ZoomCanvas.keys, canvas.keys, "zoom.fit", () => canvas, ev("0"))
      }
      case class N(name: String)
      case class E(from: String, to: String)
      val g = fx {
        val g = new GraphView[N, E](Var(Vector(N("a"), N("b"))), Var(Vector(E("a", "b"))), _.name, _.name, _.from, _.to)
        g.glides @= false
        g.size.width @= 600.0
        g.size.height @= 400.0
        g
      }
      onScreen(g) {
        eventually(g.keysFor(ev("ArrowRight")).nonEmpty) shouldBe true
        rebinds(GraphView.keys, g.keys, "graph.right", () => g, ev("ArrowRight"))
      }
    }
  }

  "A log's and a log panel's keys" should {
    "copy and go to the next match, rebound and unbound" in {
      val panel = fx(new LogPanel(new LogView()))
      onScreen(panel) {
        fx {
          panel.view.append("one\ntwo\n")
          panel.view.settle()
          panel.view.list.refresh()
        }
        fx(panel.view.list.count) shouldBe 2
        fx(panel.view.list.focus())
        fx(panel.view.list.moveTo(0))
        rebinds(LogView.keys, panel.view.keys, "log.copy", () => panel.view.list, ev("C", primary = true))
        fx(Focus.candidates(panel).headOption.foreach(_.focus()))
      }
    }
  }

  "A split's handle, a stack's panes and a scroll" should {
    "nudge, fold and scroll by their keys, rebound and unbound" in {
      val a = fx(new Container { focusable @= true })
      val b = fx(new Container { focusable @= true })
      val split = fx {
        val s = new SplitPane(a, b)
        s.size.width @= 600.0
        s.size.height @= 300.0
        s
      }
      onScreen(split) {
        rebinds(SplitHandle.keys, split.handle.keys, "split.on", () => split.handle, ev("ArrowRight"))
        rebinds(SplitHandle.keys, split.handle.keys, "split.end", () => split.handle, ev("End"))
        // along it only: across a side-by-side split's handle, Up is not its own
        takes(split.handle, ev("ArrowUp")) shouldBe false
      }
      val panes = fx(new StackedPanes(Vector(new StackedPane("One", new Container), new StackedPane("Two", new Container))))
      onScreen(panes) {
        rebinds(StackedPane.keys, panes.keys, "pane.toggle", () => panes.panes.head.header, ev(" "))
      }
      val scroll = fx(new ScrollContainer)
      // heard, not kept: an arrow scrolls it and goes on
      fx(scroll.keysFor(ev("ArrowDown"))) shouldBe None
      fx(scroll.keys.find(ev("ArrowDown"), scroll)).nonEmpty shouldBe true
      fx(scroll.keys.unbind("scroll.down"))
      fx(scroll.keys.find(ev("ArrowDown"), scroll)) shouldBe None
    }
  }

  "The focus layer's hooks" should {
    "hear the whole press, as the key alone they heard before" in {
      var heard = List.empty[String]
      val off = fx(Focus.onKeyEvent(e => {
        heard :+= (if (e.shift) "Shift+" else "") + e.name
        e.name == "F5"
      }))
      val offKey = fx(Focus.onKey(k => k == Key.F6))
      try {
        press("F5", shift = true) shouldBe true
        press("F6") shouldBe true
        // (the newest hook first: F6 is the key-only hook's, which took it)
        heard shouldBe List("Shift+F5")
      } finally fx {
        off()
        offKey()
      }
    }
  }

  "A list of shortcuts" should {
    "say what the keys do where the focus is: the focused component's keys and those of what it is in" in {
      val bar = fx {
        val b = new TabBar(Var("a"), 600.0, showOnFocus = false)
        b.add("a", "A", closable = true)
        b
      }
      onScreen(bar) {
        fx(bar("a").get.focus())
        val listed = fx(Keymap.listed.map(c => c.id -> c.chords().map(_.label).mkString(", ")))
        listed should contain("tabs.close" -> "Delete")
        listed.map(_._1) should contain("tabs.first")
        fx(Keymap.listed.find(_.id == "tabs.close").map(_.label)) shouldBe Some(everyui.i18n.Words.close)
      }
      fx(Keymap.listed.map(_.id)) should not contain "tabs.close"
    }
  }

  "The desktop's history chords (History.keys)" should {
    "give way to the keys of what has the focus, as to an app's keymap: a table's Alt+Left narrows its column" in {
      val was = fx((everyui.render.Host.path, everyui.render.Host.history))
      var heard = List.empty[String]
      fx {
        everyui.render.Host.path = "/start"
        everyui.render.Host.history = null
        everyui.render.Platform.onPath(p => heard :+= p)
        everyui.render.Platform.pushPath("/a")
      }
      def alt(code: javafx.scene.input.KeyCode): Unit = fx {
        List(javafx.scene.input.KeyEvent.KEY_PRESSED, javafx.scene.input.KeyEvent.KEY_RELEASED).foreach(kind =>
          javafx.event.Event.fireEvent(window, new javafx.scene.input.KeyEvent(kind, "", "", code, false, false, true,
            false)))
      }
      val t = fx(new DataTable(Vector(DataColumn("Name"), DataColumn("Kind")),
        (0 until 3).toVector.map(i => Vector(DataCell("row " + i), DataCell("k")))))
      try onScreen(t) {
        val grid = fx(Focus.candidates(t).find(_.semantics().role == "table").get)
        fx(grid.focus())
        eventually(grid.keysFor(ev("ArrowDown")).nonEmpty) shouldBe true
        press("ArrowDown")
        alt(javafx.scene.input.KeyCode.LEFT)
        fx(everyui.render.Platform.path()) shouldBe "/a"
        heard shouldBe Nil
        // unbound on this table, Alt+Left steps back as on anything else
        fx(t.keys.unbind("table.widerLeft"))
        alt(javafx.scene.input.KeyCode.LEFT)
        fx(everyui.render.Platform.path()) shouldBe "/start"
      } finally fx {
        everyui.render.Host.path = was._1
        everyui.render.Host.history = was._2
      }
    }
  }
}
