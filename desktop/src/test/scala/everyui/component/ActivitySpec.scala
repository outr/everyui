package everyui.component

import everyui.component.feature.MeasuredFeature
import everyui.component.types.Prop
import everyui.debug.{Debug, DebugCategory, DebugLine}
import everyui.event.Key
import everyui.kit.TabGroups
import everyui.layout.{Layout, VerticalLayout}
import everyui.render.Platform
import everyui.seam.Handled
import everyui.split.{StackedPane, StackedPanes}
import everyui.task.Frames
import everyui.{FxSpec, ui}
import reactify.*

/** What is out of sight is not active (`isActive`), for each thing that puts it there: taken out of the window, hidden
  * with what it is in, the window away, a tab not in front, a folded pane, a closed card's rows. What a tab not in front
  * is told is neither laid out, measured nor drawn, and it shows the latest of it at once as it comes to the front,
  * laid out in one pass; `activeEvery` and `whileActive` stop while it is out of sight; `--debug=events` counts what
  * each subtree at rest was asked; and with nothing at rest, a property written allocates nothing. */
class ActivitySpec extends FxSpec {
  /** A layout that counts its passes. */
  private class Counted(inner: Layout) extends Layout {
    var passes = 0
    override def layout(container: Container, children: Vector[Component]): Unit = {
      passes += 1
      inner.layout(container, children)
    }
    override def fitsWidth(): Boolean = inner.fitsWidth()
    override def neighbour(container: Container, children: Vector[Component], from: Component,
                           direction: Key): Option[Component] = inner.neighbour(container, children, from, direction)
  }

  /** A tab's content: a column of words under a counted layout. */
  private class Panel(val key: String) extends Container {
    val counted = new Counted(VerticalLayout(4.0))
    val words: TextView = new TextView {
      content @= "start"
      font.size @= 14.0
    }
    layout @= Some(counted)
    children += words
  }

  private def tabs(): (TabGroups[String], Map[String, Panel]) = fx {
    var panels = Map.empty[String, Panel]
    val g = new TabGroups[String](k => k, k => {
      val p = new Panel(k)
      panels = panels + (k -> p)
      p
    }, k => k)
    g.size.width @= 900.0
    g.size.height @= 600.0
    ui.children.clear()
    ui.children += g
    made = g :: made
    g.open("a")
    g.open("b")
    g.open("a")
    (g, panels)
  }

  // what the spec put up taken apart, its tabs with it
  // the tabs put up so far, taken apart as each test ends, what they hold with them
  private var made: List[Component] = Nil

  private def cleared(): Unit = fx {
    made.foreach(_.dispose())
    made = Nil
    ui.children.clear()
    everyui.focus.Focus.focused @= None
  }

  /** What `f` asks of the platform while it runs and the turns after: frames woken, and sizes read of `of`. */
  private def asked(of: Component)(f: => Unit): (Int, Int) = {
    var wakes = 0
    var reads = 0
    fx {
      Frames.watched = true
      Frames.watcher = w => if (w == "wake") wakes += 1
      MeasuredFeature.heard = Some(c => if (c eq of) reads += 1)
    }
    try {
      fx(f)
      fx(())
      fx(())
      fx((wakes, reads))
    } finally fx {
      Frames.watched = false
      Frames.watcher = _ => ()
      MeasuredFeature.heard = None
    }
  }

  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "isActive" should {
    "follow being in the window, and what it is in being hidden" in {
      val (box, inner) = fx {
        ui.children.clear()
        val inner = new Container
        val box = new Container
        box.children += inner
        (box, inner)
      }
      fx(inner.isActive()) shouldBe false
      fx(ui.children += box)
      fx(inner.isActive()) shouldBe true
      fx(box.visible @= false)
      fx(inner.isActive()) shouldBe false
      fx(box.visible @= true)
      fx(inner.isActive()) shouldBe true
      fx(ui.children -= box)
      fx(inner.isActive()) shouldBe false
      fx(ui.children += box)
      fx(inner.isActive()) shouldBe true
      fx(box.dispose())
    }

    "be false while the window is away, and true again as it is back" in {
      val c = fx {
        ui.children.clear()
        val c = new Container
        ui.children += c
        c
      }
      var heard: List[Boolean] = Nil
      fx(c.isActive.attach(on => heard = heard :+ on))
      fx(Platform.away())
      fx(c.isActive()) shouldBe false
      fx(Activity.isResting(c)) shouldBe true
      fx(Platform.resumed())
      fx(c.isActive()) shouldBe true
      fx(Activity.isResting(c)) shouldBe false
      fx(heard) shouldBe List(false, true)
      cleared()
    }

    "be true for the tab in front of its group alone" in {
      val (g, panels) = tabs()
      try {
        val (a, b) = (panels("a"), panels("b"))
        fx(a.words.isActive()) shouldBe true
        fx(b.words.isActive()) shouldBe false
        fx(Activity.isResting(b.words)) shouldBe true
        fx(g.open("b"))
        fx(a.words.isActive()) shouldBe false
        fx(b.words.isActive()) shouldBe true
        fx(Activity.isResting(a.words)) shouldBe true
        fx(Activity.isResting(b.words)) shouldBe false
      } finally cleared()
    }

    "be false in a folded pane, and true as it opens" in {
      val (pane, content) = fx {
        ui.children.clear()
        val content = new Container
        content.size.height @= 100.0
        val pane = new StackedPane("Folders", content)
        val stack = new StackedPanes(Vector(pane, new StackedPane("Chats", new Container)))
        stack.glide @= 0.0
        stack.size.width @= 300.0
        stack.size.height @= 500.0
        ui.children += stack
        (pane, content)
      }
      try {
        fx(content.isActive()) shouldBe true
        fx(pane.collapsed @= true)
        fx(content.isActive()) shouldBe false
        fx(Activity.isResting(content)) shouldBe true
        fx(pane.collapsed @= false)
        fx(content.isActive()) shouldBe true
        fx(Activity.isResting(content)) shouldBe false
      } finally cleared()
    }

    "be false for a closed card's rows, and true as it opens" in {
      val (open, row) = fx {
        ui.children.clear()
        val open = Var(true)
        val card = new SectionCard(open)
        card.title @= "Tasks"
        card.size.width @= 320.0
        val row = new Container
        row.size.height @= 40.0
        card.rows @= Vector(row)
        ui.children += card
        (open, row)
      }
      try {
        fx(row.isActive()) shouldBe true
        fx(open @= false)
        fx(row.isActive()) shouldBe false
        fx(Activity.isResting(row)) shouldBe true
        fx(open @= true)
        fx(row.isActive()) shouldBe true
      } finally cleared()
    }
  }

  "A tab not in front" should {
    "neither lay out, measure nor draw what it is told, and show the latest of it at once, in one pass, as it comes to the front" in {
      val (g, panels) = tabs()
      try {
        val b = panels("b")
        fx(b.counted.passes = 0)
        val (wakes, reads) = asked(b.words) {
          var i = 1
          while (i <= 50) {
            b.words.content @= "change number " + ("x" * i)
            i += 1
          }
        }
        wakes shouldBe 0
        reads shouldBe 0
        fx(b.counted.passes) shouldBe 0
        fx(b.words.node.getText()) shouldBe "start"
        fx(b.words.content()) shouldBe "change number " + ("x" * 50)

        // to the front: the words as last written, measured as they are, laid out once
        val (_, readsBack) = asked(b.words)(g.open("b"))
        fx(b.words.node.getText()) shouldBe "change number " + ("x" * 50)
        fx(b.counted.passes) shouldBe 1
        readsBack should be >= 1
        val wide = fx {
          val same = new TextView
          same.font.size @= 14.0
          same.content @= "change number " + ("x" * 50)
          ui.children += same
          val w = same.size.width()
          same.dispose()
          w
        }
        fx(b.words.size.width()) shouldBe wide
      } finally cleared()
    }

    "lay out once, as it comes to the front, a list built again and again behind" in {
      val (g, panels) = tabs()
      try {
        val b = panels("b")
        fx(b.counted.passes = 0)
        fx {
          var i = 0
          while (i < 20) {
            b.children.replaceMaking(Vector(b.words) ++ (0 until 10).map(n => TextView("row " + n + "." + i)))
            i += 1
          }
        }
        fx(())
        fx(b.counted.passes) shouldBe 0
        fx(g.open("b"))
        fx(b.counted.passes) shouldBe 1
        fx(b.children().size) shouldBe 11
        // every row placed under the one before it
        val tops = fx(b.children().map(_.position.top()))
        tops shouldBe tops.sorted
        tops.distinct.size shouldBe 11
      } finally cleared()
    }

    "be brought up to date where its size is needed (catchUp), and stay at rest" in {
      val (_, panels) = tabs()
      try {
        val b = panels("b")
        fx(b.words.content @= "a longer line of words than before")
        fx(b.words.node.getText()) shouldBe "start"
        fx(Activity.catchUp(b.words))
        fx(b.words.node.getText()) shouldBe "a longer line of words than before"
        fx(b.words.size.width()) should be > 100.0
        fx(Activity.isResting(b.words)) shouldBe true
        fx(b.words.content @= "again")
        fx(b.words.node.getText()) shouldBe "a longer line of words than before"
      } finally cleared()
    }

    "be kept up to date where the app keeps it live (the intercept), or turns tabs off (the Policy)" in {
      val intercept = fx(Activity.changes.intercept)
      fx(intercept @= Some((e: RestChange) => if (e.cause == RestCause.Tab) Handled.Yes else Handled.No))
      try {
        val (_, panels) = tabs()
        val b = panels("b")
        fx(Activity.isResting(b.words)) shouldBe false
        fx(b.words.isActive()) shouldBe false
        fx(b.words.content @= "live")
        fx(b.words.node.getText()) shouldBe "live"
      } finally {
        fx(intercept @= None)
        cleared()
      }
      val (_, panels) = tabs()
      try {
        val b = panels("b")
        fx(Activity.isResting(b.words)) shouldBe true
        fx(Activity.defaults.rests @= Rests(tabs = false))
        fx(Activity.isResting(b.words)) shouldBe false
        fx(b.words.node.getText()) shouldBe "start"
        fx(b.words.content @= "kept")
        fx(b.words.node.getText()) shouldBe "kept"
        fx(Activity.defaults.rests.reset())
        fx(Activity.isResting(b.words)) shouldBe true
      } finally {
        fx(Activity.defaults.rests.reset())
        cleared()
      }
    }
  }

  "activeEvery and whileActive" should {
    "run only while what they are for is active, and at once where one fell due meanwhile" in {
      val (g, panels) = tabs()
      try {
        val b = panels("b")
        var runs = 0
        var started = 0
        var stopped = 0
        val stop = fx(b.activeEvery(0.05)(runs += 1))
        fx(b.whileActive(() => {
          started += 1
          () => stopped += 1
        }))
        fx((started, stopped)) shouldBe (0, 0)
        Thread.sleep(300)
        fx(runs) shouldBe 0
        // overdue by now: run at once as it comes to the front, read in the turn that brought it there (a turn later is a
        // period later where this thread was held up 50 ms in between, and the run after it had come too)
        fx {
          g.open("b")
          (started, stopped, runs)
        } shouldBe ((1, 0, 1))
        eventually(runs >= 3) shouldBe true
        fx(g.open("a"))
        fx((started, stopped)) shouldBe (1, 1)
        val behind = fx(runs)
        Thread.sleep(300)
        fx(runs) shouldBe behind
        fx(Platform.away())
        fx(g.open("b"))
        // in front, but the window away
        fx(b.isActive()) shouldBe false
        Thread.sleep(200)
        fx(runs) shouldBe behind
        fx {
          Platform.resumed()
          runs
        } shouldBe behind + 1
        fx(stop())
        val stoppedAt = fx(runs)
        Thread.sleep(300)
        fx(runs) shouldBe stoppedAt
      } finally cleared()
    }
  }

  "--debug=events" should {
    "say each subtree at rest with what it was asked meanwhile, and what it caught up as it woke" in {
      val (g, panels) = tabs()
      var heard: List[DebugLine] = Nil
      val listening = fx(Debug.lines.attach(l => heard = heard :+ l))
      try {
        val b = panels("b")
        fx {
          Debug.toLog = false
          Debug.enable(DebugCategory.Events)
          Debug.report()
          heard = Nil
          var i = 0
          while (i < 10) {
            b.words.content @= "words " + i
            b.words.color @= everyui.Color.fromHex(if (i % 2 == 0) "#ff0000" else "#00ff00")
            i += 1
          }
          Debug.report()
        }
        val rest = fx(heard).filter(l => l.reason == "at rest" && l.field("why") == "tab")
        rest.size shouldBe 1
        rest.head.field("deferred") shouldBe "20"
        rest.head.field("owed") shouldBe "2"
        fx(heard).find(_.reason == "resting").map(_.field("deferred")) shouldBe Some("20")
        fx { heard = Nil }
        fx(g.open("b"))
        val woke = fx(heard).filter(_.reason == "woke")
        woke.map(_.field("writes")) should contain("2")
        woke.find(_.field("writes") == "2").map(_.field("deferred")) shouldBe Some("20")
      } finally {
        fx {
          Debug.disable()
          Debug.toLog = true
          Debug.lines.reactions -= listening
        }
        cleared()
      }
    }
  }

  "A property written" should {
    "allocate no more for what rests, awake or at rest, than one of nothing (a write's own Var), and nothing more again" in {
      val (_, panels) = tabs()
      val (plain, awake, behind) = fx {
        val words = panels("a").words
        val hidden = panels("b").words
        (new Prop[Boolean](false, _ => ()), words.own(new Prop[Boolean](false, _ => ())),
          hidden.own(new Prop[Boolean](false, _ => ())))
      }
      fx(Activity.isResting(panels("a").words)) shouldBe false
      fx(Activity.isResting(panels("b").words)) shouldBe true
      def writes(p: Prop[Boolean]): Unit = {
        var i = 0
        while (i < 200000) {
          p @= (i % 2 == 0)
          i += 1
        }
      }
      // warmed first, and the least of three runs (a method the JIT compiles again on a busy machine puts back the
      // objects it had done away with, which is the JIT's allocation: SeamCostSpec)
      def least(p: Prop[Boolean]): Long = {
        allocated(writes(p))
        math.min(allocated(writes(p)), math.min(allocated(writes(p)), allocated(writes(p))))
      }
      val base = least(plain)
      List("awake" -> awake, "at rest" -> behind).foreach { case (name, p) =>
        val bytes = least(p)
        info(name + ", written 200,000 times: " + bytes.toString + " bytes allocated, " + base.toString + " for one of " +
          "nothing")
        withClue(name + ": ")(bytes should be < base + 512L)
      }
      cleared()
    }
  }
}
