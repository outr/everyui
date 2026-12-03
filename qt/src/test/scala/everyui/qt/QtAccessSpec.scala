package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a screen reader reads of the app, read as Orca reads it: the example's `--demo=access` (AccessDemo) as a program
  * on an X display of the spec's own (QtOnDisplay) at 1 and 1.75 screen pixels to the window's, with an AT-SPI bus of
  * the spec's own beside it (AtSpiBus: a session bus, the AT-SPI bus and its registry, none of them the person's) and a
  * reader of the spec's own on it (AtSpi, over EveryUI's D-Bus client). Drawn by the renderer the specs' own layer draws
  * with (QtOnDisplay.renderer: quick, the default, in `test`; raster in `rasterTest`), it must read the same either way
  * (DESIGN.md: "Accessibility on Quick"): the app's two windows and nothing else, each where it is on the screen; each
  * part's role, name, states, value, words and place, a turned box where it is drawn; the embed's guest's own page nested
  * under the embed; and as the keys move the focus, the focus told, a field's caret and words, a window made active, and an
  * announcement. Places are the X screen's pixels, as Orca's pointer and a magnifier have them: the window's pixels
  * times the scale (DESIGN.md: "Accessibility on Quick", "Coordinates"), on the screen and in the window.
  * A heading says its level.
  * What a reader is told to pass over (`readerHidden`) is out of the tree, with all it holds, until it is not.
  * A field says its label, and a button the words that describe it, as relations, and those words say them back.
  * A table says its rows, columns, cells and headers.
  * The guest's page is held as raster holds it: under the embed, its web view, then its document.
  */
class QtAccessSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val renderer = QtOnDisplay.renderer
  /** Where the window is put on the screen (`--position`), and its size. */
  private val (wx, wy, ww, wh) = (60, 40, 900, 640)

  private def read(scale: String): AtSpiSeen = {
    val dir = new File("target/everyui-qt-access-spec/" + renderer + "-" + scale).getAbsoluteFile
    dir.mkdirs()
    val treeRead = new File(dir, "tree-read")
    val eventsRead = new File(dir, "events-read")
    val popoverRead = new File(dir, "popover-read")
    List(treeRead, eventsRead, popoverRead).foreach(_.delete())
    val (ol, ot, ow, oh) = AccessDemo.at("opener")
    val (fl, ft, fw, fh) = AccessDemo.at("field")
    val walk = List("until:access up:60", "until:access second up:60", "until:access guest ready:90", "activate",
      "wait:1", "log:tree", "await:" + treeRead.getPath + ":180",
      "log:keys", "wkey:Tab", "wait:0.5", "wkey:Enter", "until:access pressed:10", "wait:0.5", "wkey:Tab", "wait:0.5",
      "wclick:" + (fl + fw - 4) + ":" + (ft + fh / 2), "wait:0.5", "wkey:End", "wait:0.3", "typein:X", "wait:0.5",
      "wkey:Tab", "wait:0.5", "log:end", "await:" + eventsRead.getPath + ":60",
      "wclick:" + (ol + ow / 2) + ":" + (ot + oh / 2), "until:access popover up:10", "wait:0.5", "log:popover",
      "await:" + popoverRead.getPath + ":60", "quit").mkString(";")
    var bus: Option[AtSpiBus] = None
    var reader: Option[AtSpi] = None
    var windows = List.empty[AtSpiNode]
    var tree = List.empty[AtSpiRead]
    var alerts = List.empty[(String, String)]
    var hits = Map.empty[String, Option[AtSpiNode]]
    var later = List.empty[(AtSpiNode, List[AtSpiRead])]
    var tables = Map.empty[AtSpiNode, AtSpiTable]
    var windowHits = Map.empty[String, Option[AtSpiNode]]
    var apps = List.empty[String]
    def logged(log: File, words: String, seconds: Double): Boolean = {
      val until = System.nanoTime() + (seconds * 1e9).toLong
      def has: Boolean = log.isFile && new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(words)
      while (!has && System.nanoTime() < until) Thread.sleep(100L)
      has
    }
    try {
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=access", "--size=" + ww + "x" + wh,
        "--position=" + wx + "," + wy, "--assets=" + QtOnDisplay.assets), walk, scale, dir, seconds = 300,
        renderer = renderer,
        env = { display =>
          val b = new AtSpiBus(display, new File(dir, "bus"))
          bus = Some(b)
          val r = new AtSpi(b.path)
          reader = Some(r)
          val until = System.nanoTime() + 20000000000L
          while (!r.registryUp && b.registryAlive && System.nanoTime() < until) Thread.sleep(50L)
          // what Orca listens for
          r.listen("object:state-changed:", "object:text-caret-moved", "object:text-changed:", "object:announcement",
            "focus:", "window:")
          b.env
        },
        alongside = { log =>
          if (logged(log, "[walk] log:tree", 240)) reader.foreach { r =>
            def readAll(): Unit = {
              val all = r.apps
              apps = all.map(r.name)
              // (the app's: the one with windows)
              windows = all.map(r.children).find(_.exists(w => r.role(w) == "frame")).getOrElse(Nil)
              tree = windows.flatMap(w => r.walk(w)).map((n, depth) => AtSpiRead.of(r, n, depth))
            }
            // (the guest's page is read once its engine has built its tree, as it does once asked)
            val until = System.nanoTime() + 30000000000L
            readAll()
            while (!tree.exists(t => t.name == "Guest button") && System.nanoTime() < until) {
              Thread.sleep(250L)
              readAll()
            }
            // what is at the middle of some of them (where the app put them; the guest's button where it was read), asked
            // of their window as Orca asks what the pointer is over
            def windowAt(x: Double): Option[AtSpiNode] = windows.find(w => math.abs(r.extents(w)._1 - x) <= 1.0)
            def found(box: (Double, Double, Double, Double), window: Double): Option[AtSpiNode] =
              windowAt(window).flatMap(w => r.at(w, (box._1 + box._3 / 2).toInt, (box._2 + box._4 / 2).toInt))
            val s = AccessDemo.second
            val (sl, st, sw, sh) = AccessDemo.secondButton
            val f = scale.toDouble
            hits = Map("Save" -> found(inWindow(AccessDemo.at("button"), scale), wx * f),
              "field" -> found(inWindow(AccessDemo.at("field"), scale), wx * f),
              "Guest button" -> tree.find(_.name == "Guest button").flatMap(g =>
                found((g.extents._1.toDouble, g.extents._2.toDouble, g.extents._3.toDouble, g.extents._4.toDouble), wx * f)),
              "Second window button" -> found(onScreen((s.x + sl, s.y + st, sw, sh), scale), s.x * f))
            // and asked in the window's own coordinates, as Orca asks what the pointer is over
            val (bl, bt, bw, bh) = AccessDemo.at("button")
            windowHits = Map("Save" -> windowAt(wx * f).flatMap(w => r.at(w, ((bl + bw / 2) * f).toInt,
              ((bt + bh / 2) * f).toInt, 1)))
            tables = tree.filter(_.interfaces.contains("Table")).map(t => t.node -> AtSpiTable.of(r, t.node)).toMap
            treeRead.createNewFile()
            // the walk's keys, until the last focus is heard (the box of lines'), then a moment for what follows it
            if (logged(log, "[walk] log:end", 120)) {
              val area = tree.find(t => t.role == "text" && t.text == "first line\nsecond line").map(_.node)
              val till = System.nanoTime() + 10000000000L
              while (!r.events.exists(e => area.contains(e.of) && e.member == "StateChanged" && e.detail == "focused" &&
                e.one == 1) && System.nanoTime() < till) Thread.sleep(50L)
              Thread.sleep(300L)
              // what was shown as an alert meanwhile (an announcement before Qt 6.8)
              alerts = r.events.filter(e => e.member == "StateChanged" && e.detail == "showing" && e.one == 1)
                .map(_.of).distinct.map(n => (r.role(n), r.name(n)))
            }
            eventsRead.createNewFile()
            // the app's windows again once the popover is open, and what is at its button's middle, asked of its window
            if (logged(log, "[walk] log:popover", 60)) {
              val app = r.apps.map(r.children).find(_.exists(w => r.role(w) == "frame")).getOrElse(Nil)
              later = app.map(w => w -> r.walk(w).map((n, depth) => AtSpiRead.of(r, n, depth)))
              hits = hits + ("Popover button" -> later.find(_._2.exists(_.name == "Popover button")).flatMap { (w, all) =>
                all.find(_.name == "Popover button").flatMap { b =>
                  val (x, y, bw, bh) = b.extents
                  r.at(w, x + bw / 2, y + bh / 2)
                }
              })
            }
            popoverRead.createNewFile()
          }
        })
      AtSpiSeen(ran, apps, windows, tree, reader.map(_.events).getOrElse(Nil), alerts, hits, later, tables, windowHits)
    } finally {
      reader.foreach(_.close())
      bus.foreach(_.stop())
    }
  }

  private def near(got: (Int, Int, Int, Int), want: (Double, Double, Double, Double)): Boolean =
    List(got._1 - want._1, got._2 - want._2, got._3 - want._3, got._4 - want._4).forall(d => math.abs(d) <= 1.0)
  /** A box of the window's pixels on the screen at `scale`, in the screen's (QtOnDisplay's one screen, at its corner). */
  private def onScreen(b: (Double, Double, Double, Double), scale: String): (Double, Double, Double, Double) = {
    val f = scale.toDouble
    (b._1 * f, b._2 * f, b._3 * f, b._4 * f)
  }
  /** A box of the main window's on the screen at `scale`. */
  private def inWindow(b: (Double, Double, Double, Double), scale: String): (Double, Double, Double, Double) =
    onScreen((wx + b._1, wy + b._2, b._3, b._4), scale)

  for (scale <- List("1", "1.75")) {
    s"A window drawn by $renderer at a scale of $scale, as a screen reader reads it" should {
      lazy val seen = read(scale)
      val f = scale.toDouble
      def main: AtSpiRead = seen.windows.flatMap(seen.at).find(w => math.abs(w.extents._1 - wx * f) <= 1.0).get

      "be the app's two windows alone, each where it is on the screen" in withClue(seen.clue) {
        seen.ran.code shouldBe 0
        seen.apps.count(_ == "everyui") shouldBe 1
        seen.windows.map(w => seen.at(w).map(_.role).getOrElse("")) shouldBe List("frame", "frame")
        val frames = seen.windows.flatMap(seen.at)
        frames.exists(w => near(w.extents, onScreen((wx, wy, ww, wh), scale))) shouldBe true
        val s = AccessDemo.second
        frames.exists(w => near(w.extents, onScreen((s.x, s.y, s.width, s.height), scale))) shouldBe true
        main.states should contain allOf("active", "showing", "visible")
      }

      "say each part's role, name, states, value and words" in withClue(seen.clue) {
        seen.find("heading", "Access check") should not be empty
        seen.find("push button", "Save").get.states should contain("focusable")
        seen.find("push button", "Save").get.actions should contain("Press")
        seen.find("check box", "Remember me").get.states should contain allOf("checkable", "checked")
        seen.find("slider", "Volume").get.value shouldBe ((40.0, 0.0, 100.0))
        seen.find("graphic", "A red square") should not be empty
        val field = seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace")
        field.map(_.name) shouldBe Some("Name")
        field.get.states should contain allOf("editable", "focusable")
        seen.tree.find(t => t.role == "text" && t.text == "first line\nsecond line").get.states should
          contain("multi-line")
        val list = seen.find("list", "Fruit").get
        seen.tree.filter(t => t.role == "list item" && seen.under(t, list)).map(_.name) shouldBe AccessDemo.fruit
        seen.find("label", "Turned") should not be empty
      }

      "pass over what a reader is told to, with all it holds, and read it once it is not" in withClue(seen.clue) {
        seen.find("push button", "Covered button") shouldBe None
        seen.tree.exists(_.name == "Covered words") shouldBe false
        // (the popover's opener shows it to a reader again)
        seen.later.flatMap(_._2).exists(t => t.role == "push button" && t.name == "Covered button") shouldBe true
      }

      "say a heading's level" in withClue(seen.clue) {
        seen.find("heading", "Access check").get.attributes.get("level") shouldBe Some("1")
        seen.find("heading", "Details").get.attributes.get("level") shouldBe Some("2")
      }

      "relate a field to its label, and a button to the words that describe it" in withClue(seen.clue) {
        val field = seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace").get
        val label = seen.find("label", "Name").get
        val save = seen.find("push button", "Save").get
        val hint = seen.find("label", "Saves your changes").get
        // AT-SPI's relations: 1 label-for, 2 labelled-by, 17 description-for, 18 described-by
        field.relations should contain((2, List(label.node)))
        label.relations should contain((1, List(field.node)))
        save.relations should contain((18, List(hint.node)))
        hint.relations should contain((17, List(save.node)))
      }

      "read a table by its rows, columns, cells and headers" in withClue(seen.clue) {
        val table = seen.tree.find(t => t.role == "table").get
        val read = seen.tables(table.node)
        val data = AccessDemo.table.header +: AccessDemo.table.rows
        (read.rows, read.columns) shouldBe ((data.size, data.head.size))
        def cell(row: Int, column: Int): AtSpiRead = seen.at(read.cells((row, column)).get).get
        for (row <- data.indices; column <- data(row).indices) withClue(s"($row, $column): ") {
          val c = cell(row, column)
          c.name shouldBe data(row)(column)
          c.role shouldBe (if (row == 0) "column header" else if (column == 0) "row header" else "cell")
          // each cell's index, as Chromium numbers a table's cells (row by row), and its row and column read back
          val index = read.indexes((row, column))
          index shouldBe row * data.head.size + column
          read.back(index) shouldBe ((row, column))
          val at = c.cell.get
          at.position shouldBe ((row, column))
          at.spans shouldBe ((1, 1))
          at.table shouldBe Some(table.node)
          at.columnHeaders shouldBe (if (row == 0) Nil else List(cell(0, column).node))
          at.rowHeaders shouldBe (if (row == 0 || column == 0) Nil else List(cell(row, 0).node))
        }
        read.columnHeaders shouldBe data.head.indices.map(c => Some(cell(0, c).node))
        read.rowHeaders shouldBe data.indices.map(r => if (r == 0) None else Some(cell(r, 0).node))
      }

      "place each part where it is drawn in its window, a turned box as it stands" in withClue(seen.clue) {
        for ((role, name, part) <- List(("push button", "Save", "button"), ("check box", "Remember me", "check"),
          ("slider", "Volume", "slider"), ("graphic", "A red square", "picture"), ("list", "Fruit", "list")))
          withClue(name + ": ") {
            near(seen.find(role, name).get.extents, inWindow(AccessDemo.at(part), scale)) shouldBe true
          }
        val field = seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace").get
        near(field.extents, inWindow(AccessDemo.at("field"), scale)) shouldBe true
        // a quarter turn about its middle: as tall as it was wide, about the same middle
        val (tl, tt, tw, th) = AccessDemo.at("turned")
        val turned = seen.tree.find(t => t.role == "panel" && seen.tree.exists(l => l.name == "Turned" &&
          l.parent.contains(t.node))).get
        near(turned.extents, inWindow((tl + (tw - th) / 2, tt + (th - tw) / 2, th, tw), scale)) shouldBe true
        // and the second window's own, at its own place
        val s = AccessDemo.second
        val (sl, st, sw, sh) = AccessDemo.secondButton
        near(seen.find("push button", "Second window button").get.extents,
          onScreen((s.x + sl, s.y + st, sw, sh), scale)) shouldBe true
      }

      "place each part in the screen's pixels in its window too, as Orca asks, and a field's letters" in
        withClue(seen.clue + "\nwindow hits: " + seen.windowHits) {
          val save = seen.find("push button", "Save").get
          near(save.inWindow, onScreen(AccessDemo.at("button"), scale)) shouldBe true
          seen.windowHits("Save") shouldBe Some(save.node)
          // the field's first letter inside the field, where it is on the screen
          val field = seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace").get
          val (lx, ly, lw, lh) = field.letter
          val (fx, fy, fw, fh) = field.extents
          (lw > 0 && lh > fh / 2 && lx >= fx - 1 && ly >= fy - 1 && lx + lw <= fx + fw + 1 && ly + lh <= fy + fh + 1) shouldBe
            true
        }

      "find what is at a point of the screen, as the pointer is read" in withClue(seen.clue + "\nhits: " + seen.hits) {
        seen.hits("Save") shouldBe seen.find("push button", "Save").map(_.node)
        seen.hits("field") shouldBe seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace").map(_.node)
        seen.hits("Guest button") shouldBe seen.find("push button", "Guest button").map(_.node)
        seen.hits("Second window button") shouldBe seen.find("push button", "Second window button").map(_.node)
      }

      "hold a popover as a window of its own, where it is on the screen" in withClue(seen.clue + "\nlater: " +
        seen.later.map((w, all) => w.toString + "\n" + all.map(r => "  " * r.depth + r.role + " \"" + r.name + "\" " +
          r.extents).mkString("\n")).mkString("\n") + "\nhits: " + seen.hits) {
        seen.later.size shouldBe 3
        val all = seen.later.map(_._2).find(_.exists(_.name == "Popover button")).get
        val box = all.head.extents
        // beside the point, inside the screen (QtOnDisplay's 2600 by 1700 of its pixels), as TrayPopover puts it
        val (x, y) = AccessDemo.popoverAt
        val (w, h) = AccessDemo.popoverSize
        val (sw, sh) = (2600.0 / f, 1700.0 / f)
        val left = math.max(0.0, math.min(sw - w, if (x > sw / 2) x - w else x.toDouble))
        val top = math.max(0.0, math.min(sh - h, if (y > sh / 2) y - h - 8.0 else y + 8.0))
        near(box, onScreen((left.toInt.toDouble, top.toInt.toDouble, w, h), scale)) shouldBe true
        val button = all.find(_.name == "Popover button").get
        val (pl, pt, pw, ph) = AccessDemo.popoverButton
        near(button.extents, (box._1 + pl * f, box._2 + pt * f, pw * f, ph * f)) shouldBe true
        seen.hits("Popover button") shouldBe Some(button.node)
      }

      "nest the embed's guest's own page under the embed, where the embed is" in withClue(seen.clue) {
        val guest = seen.find("push button", "Guest button").get
        val heading = seen.find("heading", "Guest heading").get
        val (el, et, ew, eh) = inWindow(AccessDemo.at("embed"), scale)
        val embed = seen.tree.filter(t => seen.under(guest, t) && t.role == "panel" && near(t.extents, (el, et, ew, eh)))
        embed should not be empty
        seen.under(heading, embed.last) shouldBe true
        for (g <- List(guest, heading)) {
          val (x, y, w, h) = g.extents
          (x >= el - 1 && y >= et - 1 && x + w <= el + ew + 1 && y + h <= et + eh + 1 && w > 0 && h > 0) shouldBe true
        }
        // its parents lead back up to the window, as its place in the tree does
        def up(n: AtSpiNode, hops: Int): List[AtSpiNode] =
          if (hops == 0) Nil else seen.at(n).flatMap(_.parent).toList.flatMap(p => p :: up(p, hops - 1))
        up(guest.node, 40) should contain(embed.last.node)
      }

      "hold the guest's page as raster holds it: under the embed, its web view, then its document" in
        withClue(seen.clue) {
          val (el, et, ew, eh) = inWindow(AccessDemo.at("embed"), scale)
          val embed = seen.tree.filter(t => t.role == "panel" && near(t.extents, (el, et, ew, eh))).last
          val heading = seen.find("heading", "Guest heading").get
          // what is between the embed and the guest's heading, down the reader's walk: raster's web view (a widget,
          // a filler where the embed is), then the page's document
          val between = seen.tree.slice(seen.tree.indexOf(embed) + 1, seen.tree.indexOf(heading))
            .filter(t => seen.under(heading, t))
          between.map(t => (t.depth - embed.depth, t.role)) shouldBe List((1, "filler"), (2, "web document"))
          near(between.head.extents, (el, et, ew, eh)) shouldBe true
          // and up again the same way
          between.last.parent shouldBe Some(between.head.node)
          between.head.parent shouldBe Some(embed.node)
        }

      "tell the focus, a field's caret and words, the window made active, and an announcement" in withClue(seen.clue) {
        def node(role: String, name: String): AtSpiNode = seen.find(role, name).get.node
        val field = seen.tree.find(t => t.role == "text" && t.text == "Ada Lovelace").get.node
        val area = seen.tree.find(t => t.role == "text" && t.text == "first line\nsecond line").get.node
        val keys = seen.events
        def focused(n: AtSpiNode): Int = keys.indexWhere(e => e.of == n && ((e.member == "StateChanged" &&
          e.detail == "focused" && e.one == 1) || (e.kind == "Focus" && e.member == "Focus")))
        keys.exists(e => e.of == main.node && e.kind == "Window" && e.member == "Activate") shouldBe true
        val save = focused(node("push button", "Save"))
        val remember = focused(node("check box", "Remember me"))
        val typing = focused(field)
        val next = focused(area)
        save should be >= 0
        remember should be > save
        typing should be > remember
        next should be > typing
        // the caret past the letter typed at the end
        val carets = keys.drop(remember).filter(e => e.of == field && e.member == "TextCaretMoved").map(_.one)
        carets.lastOption shouldBe Some(13)
        keys.exists(e => e.of == field && e.member == "TextChanged" && e.detail.startsWith("insert") &&
          e.one == 12 && e.carried == "X") shouldBe true
        // said as an announcement (Qt 6.8 on), or before it as an alert of its own shown with the words
        val said = keys.exists(e => e.member == "Announcement" && e.carried == "Saved") ||
          seen.alerts.exists((role, name) => role.startsWith("alert") && name == "Saved")
        said shouldBe true
      }
    }
  }
}
