package everyui.list

import everyui.error.Errors
import everyui.focus.Focus
import everyui.layout.LayoutPass
import everyui.perf.Quality
import everyui.{FxSpec, ui}
import reactify.*

/** Rows kept by key (`VirtualList.rowsByKey`, `RichList.rowsByKey`): an item put in near the top of a hundred makes
  * one row (or takes one put away) and hands nothing to the rows of the items that were there, where rows by place
  * hand every row after it the next item; one taken out lets its row go; the rows that show keep their places on the
  * screen as items come and go above them, and a list at its very start shows an item put in at the top; the cursor
  * and the choice follow their items, and go to the nearest one left when theirs goes; a key held twice is told once
  * and the rows are handed out by place. The same for a rich list's channels under a team's header. */
class KeyedRowsSpec extends FxSpec {
  case class Chat(id: String, title: String)

  override def afterAll(): Unit = {
    fx {
      ui.children.clear()
      Focus.focused @= None
    }
    super.afterAll()
  }

  // a list of `n` items ("i0", "i1", …; an item's key is what comes before any "="), ten rows of 28 tall, each item
  // handed to a row counted (`binds`)
  private class Counted(n: Int, byKey: Boolean) {
    var binds: List[String] = Nil
    val items: Var[Vector[String]] = Var(Vector.tabulate(n)(i => "i" + i.toString))
    val list: VirtualList[String] = new VirtualList[String](items, (s: String) => s.takeWhile(_ != '='),
      (s: String) => s, 28.0)(() => {
      val row = new TextRow[String]((s: String) => s)
      row.item.attach(i => i.foreach(s => binds = binds :+ s))
      row
    })
    list.rowsByKey @= byKey
    list.size.width @= 300.0
    list.size.height @= 280.0
  }

  private def shown(n: Int, byKey: Boolean = true): Counted = {
    val c = fx {
      Quality.forget()
      ui.children.clear()
      val c = new Counted(n, byKey)
      ui.children += c.list
      LayoutPass.settle()
      c
    }
    eventually(c.list.rowsMade > 0) shouldBe true
    fx(c.binds = Nil)
    c
  }

  // the rows placed, by their items' keys
  private def placedRows[X](l: VirtualList[X]): Map[String, ListRow[X]] =
    (0 until l.count).flatMap(i => l.rowAt(i).flatMap(r => r.item().map(t => l.keyOf(t) -> r))).toMap

  private def change(c: Counted)(f: Vector[String] => Vector[String]): Unit = fx {
    c.items @= f(c.items())
    LayoutPass.settle()
  }

  "A list with its rows kept by key" should {
    "make one row for an item put in near the top of a hundred, and hand nothing to the others" in {
      val c = shown(100)
      val before = fx(placedRows(c.list))
      val made = fx(c.list.rowsMade)
      change(c)(_.patch(2, Vector("new"), 0))
      fx(c.binds) shouldBe List("new")
      fx(c.list.rowsMade) should be <= made + 1
      val after = fx(placedRows(c.list))
      before.foreach { case (k, r) => after.get(k).foreach(a => (a eq r) shouldBe true) }
      // each where its item now is
      fx(c.list.rowAt(2).flatMap(_.item())) shouldBe Some("new")
      fx(c.list.rowAt(3).flatMap(_.item())) shouldBe Some("i2")
      fx(c.list.rowAt(3).map(_.position.top())) shouldBe Some(fx(c.list.top(3)))
    }
    "hand every row after it the next item where its rows are by place, as before" in {
      val c = shown(100, byKey = false)
      change(c)(_.patch(2, Vector("new"), 0))
      fx(c.binds.size) should be > 1
    }
    "let one row go for an item taken out, and hand nothing to the others" in {
      val c = shown(100)
      val before = fx(placedRows(c.list))
      val made = fx(c.list.rowsMade)
      val gone = before("i3")
      change(c)(_.filterNot(_ == "i3"))
      fx(c.list.rowsMade) shouldBe made
      // the row let go is put away, or given to an item come into reach at the end, never one shown before
      fx(c.binds.forall(k => !before.contains(k))) shouldBe true
      fx(c.binds.size) should be <= 1
      val after = fx(placedRows(c.list))
      after.get("i3") shouldBe None
      before.foreach { case (k, r) => if (k != "i3") after.get(k).foreach(a => (a eq r) shouldBe true) }
      fx(gone.item().forall(t => !before.contains(t))) shouldBe true
    }
    "hand a changed item to its own row, in place" in {
      val c = shown(100)
      val row = fx(placedRows(c.list)("i4"))
      change(c)(_.map(s => if (s == "i4") "i4=renamed" else s).patch(1, Vector("new"), 0))
      fx(c.binds.toSet) shouldBe Set("new", "i4=renamed")
      fx(row.item()) shouldBe Some("i4=renamed")
      fx(c.list.rowAt(5).exists(_ eq row)) shouldBe true
    }
    "keep the rows that show where they are as items come and go above them" in {
      val c = shown(100)
      fx {
        c.list.scrollTop(28.0 * 30.0)
        LayoutPass.settle()
      }
      val row = fx(placedRows(c.list)("i30"))
      val at = fx(row.position.top())
      fx(c.binds = Nil)
      change(c)(_.patch(2, Vector("new", "newer"), 0))
      fx(c.list.offset()) shouldBe 28.0 * 32.0
      fx(row.position.top()) shouldBe at
      fx(row.item()) shouldBe Some("i30")
      // the items put in are above the rows made: nothing is handed
      fx(c.binds) shouldBe Nil
      change(c)(_.filterNot(s => s == "i5" || s == "new"))
      fx(c.list.offset()) shouldBe 28.0 * 30.0
      fx(row.position.top()) shouldBe at
      fx(c.binds) shouldBe Nil
    }
    "show an item put in at the top of a list at its very start" in {
      val c = shown(100)
      fx {
        c.list.scrollTo(0)
        LayoutPass.settle()
      }
      change(c)(Vector("top") ++ _)
      fx(c.list.offset()) shouldBe 0.0
      fx(c.list.rowAt(0).flatMap(_.item())) shouldBe Some("top")
      fx(c.binds) shouldBe List("top")
    }
    "keep the cursor and the choice on their items, and move them to the nearest left when theirs goes" in {
      val c = shown(100)
      fx {
        c.list.focus()
        c.list.moveTo(5)
      }
      fx(c.list.current()) shouldBe Some("i5")
      fx(c.list.selection.keys()) shouldBe Set("i5")
      change(c)(_.patch(0, Vector("new"), 0))
      fx(c.list.current()) shouldBe Some("i5")
      fx(c.list.selection.keys()) shouldBe Set("i5")
      fx(c.list.rowAt(6).exists(_.current())) shouldBe true
      change(c)(_.filterNot(_ == "i5"))
      fx(c.list.current()) shouldBe Some("i6")
      fx(c.list.selection.keys()) shouldBe Set("i6")
      fx(c.list.rowAt(6).exists(r => r.current() && r.item().contains("i6"))) shouldBe true
      // the last taken out, the one before it
      fx(c.list.moveTo(c.list.count - 1))
      fx(c.list.current()) shouldBe Some("i99")
      change(c)(_.filterNot(_ == "i99"))
      fx(c.list.current()) shouldBe Some("i98")
      fx(Focus.focused @= None)
    }
    "tell a key held twice once, and hand the rows out by place while it is" in {
      val c = shown(100)
      var problems: List[String] = Nil
      val stop = fx(Errors.onProblem(p => if (p.where == "VirtualList.rowsByKey") problems = problems :+ p.message))
      try {
        change(c)(_.patch(2, Vector("i7"), 0))
        fx(problems.size) shouldBe 1
        fx(problems.head) should include("i7")
        fx((0 until 15).forall(i => c.list.rowAt(i).forall(_.item().contains(c.items()(i))))) shouldBe true
        change(c)(_.patch(0, Vector("i9"), 0))
        fx(problems.size) shouldBe 1
        fx((0 until 15).forall(i => c.list.rowAt(i).forall(_.item().contains(c.items()(i))))) shouldBe true
        // the keys one each again, the rows are kept by key once more
        change(c)(_.drop(1).filterNot(_ == "i7"))
        fx(c.items().distinct.size) shouldBe fx(c.items().size)
        val before = fx(placedRows(c.list))
        fx(c.binds = Nil)
        change(c)(_.patch(1, Vector("new"), 0))
        fx(c.binds) shouldBe List("new")
        val after = fx(placedRows(c.list))
        before.foreach { case (k, r) => after.get(k).foreach(a => (a eq r) shouldBe true) }
        fx(problems.size) shouldBe 1
      } finally fx(stop())
    }
  }

  // a team's channels under its header, the rows kept by key, on the screen
  private def team(n: Int): (Var[Vector[RichSection[Chat]]], RichList[Chat]) = {
    val sections = Var(Vector(RichSection("team", "Team",
      Vector.tabulate(n)(i => Chat("c" + i.toString, "Channel " + i.toString)))))
    val list = fx {
      Quality.forget()
      ui.children.clear()
      val l = new RichList[Chat](sections, _.id, (c: Chat) => RichLook(c.title))
      l.rowsByKey @= true
      ui.children += l
      LayoutPass.settle()
      l
    }
    eventually(list.list.rowsMade > 0) shouldBe true
    (sections, list)
  }

  private def channels(sections: Var[Vector[RichSection[Chat]]])(f: Vector[Chat] => Vector[Chat]): Unit = fx {
    sections @= sections().map(s => s.copy(items = f(s.items)))
    LayoutPass.settle()
  }

  private def done(list: RichList[Chat]): Unit = fx {
    ui.children.clear()
    list.dispose()
  }

  private val header = GroupedList.headerKey("team")
  private def line(id: String): String = GroupedList.itemKey("team", id)

  // each item handed to a row made so far counted, by its line's key
  private def counting(list: RichList[Chat]): () => List[String] = {
    var binds: List[String] = Nil
    fx(list.list.rows.foreach(r => r.item.attach(i => i.foreach(l => binds = binds :+ l.key))))
    () => binds
  }

  "A rich list with its rows kept by key" should {
    "make one row for a channel put in near the top, handing the others nothing but its header its count" in {
      val (sections, list) = team(60)
      eventually(list.list.rowAt(1).exists(_.size.height() > 0.0)) shouldBe true
      val before = fx(placedRows(list.list))
      // the keys of the rows that show (those kept beyond the view may be put away while the new row is guessed taller
      // than it draws, and taken again once it is measured)
      val showing = fx {
        val l = list.list
        (l.indexAt(l.offset()) to l.indexAt(l.offset() + l.size.height())).flatMap(i => l.rowAt(i).flatMap(_.item()).map(_.key)).toSet
      }
      val made = fx(list.list.rowsMade)
      val binds = counting(list)
      channels(sections)(_.patch(2, Vector(Chat("new", "New")), 0))
      // no row that shows handed anything but the header its count, and the new channel bound
      fx(binds().filter(k => k != header && showing.contains(k))) shouldBe Nil
      fx(binds()) should contain(line("new"))
      fx(list.list.rowsMade) should be <= made + 1
      val after = fx(placedRows(list.list))
      before.filter { case (k, _) => showing.contains(k) }.foreach { case (k, r) => after.get(k).foreach(a => (a eq r) shouldBe true) }
      fx(list.list.rowAt(3).flatMap(_.item()).flatMap(_.item).map(_.id)) shouldBe Some("new")
      fx(list.list.rowAt(4).flatMap(_.item()).flatMap(_.item).map(_.id)) shouldBe Some("c2")
      fx(list.list.rowAt(0).flatMap(_.item()).map(_.count)) shouldBe Some(61)
      done(list)
    }
    "let one row go for a channel taken out, and hand nothing to the others" in {
      val (sections, list) = team(60)
      eventually(list.list.rowAt(1).exists(_.size.height() > 0.0)) shouldBe true
      val before = fx(placedRows(list.list))
      val made = fx(list.list.rowsMade)
      val binds = counting(list)
      channels(sections)(_.filterNot(_.id == "c3"))
      fx(list.list.rowsMade) shouldBe made
      fx(binds().filterNot(_ == header).forall(k => !before.contains(k))) shouldBe true
      fx(binds().count(_ != header)) should be <= 1
      val after = fx(placedRows(list.list))
      after.get(line("c3")) shouldBe None
      before.foreach { case (k, r) => if (k != line("c3")) after.get(k).foreach(a => (a eq r) shouldBe true) }
      done(list)
    }
    "keep the rows that show where they are as channels are put in above them, and show one put in at its start" in {
      val (sections, list) = team(200)
      eventually(list.list.rowAt(1).exists(_.size.height() > 0.0)) shouldBe true
      fx(list.list.scrollTop(list.list.top(list.list.indexOf(line("c50")))))
      eventually(placedRows(list.list).contains(line("c50"))) shouldBe true
      val row = fx(placedRows(list.list)(line("c50")))
      val at = fx(row.position.top())
      channels(sections)(_.patch(2, Vector(Chat("new", "New"), Chat("newer", "Newer")), 0))
      eventually(row.position.top() == at && row.item().flatMap(_.item).exists(_.id == "c50")) shouldBe true
      // at its very start, a channel put in at the top shows
      fx(list.list.scrollTop(0.0))
      channels(sections)(Vector(Chat("first", "First")) ++ _)
      fx(list.list.offset()) shouldBe 0.0
      fx(list.list.rowAt(1).flatMap(_.item()).flatMap(_.item).map(_.id)) shouldBe Some("first")
      done(list)
    }
    "keep the cursor on its channel, and move it to the nearest left when that goes" in {
      val (sections, list) = team(60)
      fx {
        list.focus()
        list.reveal("c5")
      }
      fx(list.list.current()) shouldBe Some(line("c5"))
      channels(sections)(_.patch(0, Vector(Chat("new", "New")), 0))
      fx(list.list.current()) shouldBe Some(line("c5"))
      fx(list.list.rowAt(7).exists(_.current())) shouldBe true
      channels(sections)(_.filterNot(_.id == "c5"))
      fx(list.list.current()) shouldBe Some(line("c6"))
      fx(Focus.focused @= None)
      done(list)
    }
    "tell a channel held twice once, and hand the rows out by place" in {
      val (sections, list) = team(60)
      var problems: List[String] = Nil
      val stop = fx(Errors.onProblem(p => if (p.where == "VirtualList.rowsByKey") problems = problems :+ p.message))
      try {
        channels(sections)(_.patch(2, Vector(Chat("c7", "Again")), 0))
        fx(problems.size) shouldBe 1
        fx((0 until 15).forall(i => list.list.rowAt(i).forall(_.item().contains(list.list(i))))) shouldBe true
        channels(sections)(_.patch(0, Vector(Chat("c9", "Again")), 0))
        fx(problems.size) shouldBe 1
      } finally {
        fx(stop())
        done(list)
      }
    }
  }
}
