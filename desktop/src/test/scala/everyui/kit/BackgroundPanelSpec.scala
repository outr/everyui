package everyui.kit

import everyui.component.{Activity, Component, Container, TextView}
import everyui.component.feature.MeasuredFeature
import everyui.layout.VerticalLayout
import everyui.render.Platform
import everyui.{FxSpec, ui}

/** Voidcraft's Clients panel, replayed: open in a tab behind another, it built its blocks again every 3 s (here every
  * 50 ms, the same requests), each time taking apart the last, about 360 in ten minutes while nobody could see it.
  * Polling with `activeEvery`, it does no work at all behind; with a timer of its own that goes on regardless, what it
  * builds behind is neither measured nor laid out, and it shows its latest blocks, laid out once, as it comes to the
  * front. */
class BackgroundPanelSpec extends FxSpec {
  /** The panel: blocks of a client's name and status, built again from what the server says at each poll. */
  private class Clients extends Container {
    var builds = 0
    layout @= Some(VerticalLayout(6.0))
    def rebuild(): Unit = {
      builds += 1
      children.replaceMaking((0 until 12).toVector.map { i =>
        val block = new Container
        block.layout @= Some(VerticalLayout(2.0))
        block.children ++= List(TextView("client " + i), TextView("connected, poll " + builds))
        block
      })
    }
  }

  private def tabs(make: () => Clients): (TabGroups[String], Clients) = fx {
    var clients: Clients = null
    val g = new TabGroups[String](k => k, k => if (k == "clients") {
      clients = make()
      clients
    } else new Container, k => k)
    g.size.width @= 900.0
    g.size.height @= 600.0
    ui.children.clear()
    ui.children += g
    made = g :: made
    g.open("clients")
    g.open("chat")
    (g, clients)
  }

  // the tabs put up so far, taken apart as each test ends, what they hold with them
  private var made: List[Component] = Nil

  private def cleared(): Unit = fx {
    made.foreach(_.dispose())
    made = Nil
    ui.children.clear()
    everyui.focus.Focus.focused @= None
  }

  "The Clients panel in a tab behind another" should {
    "poll, build and take apart nothing while it is behind, polling with activeEvery" in {
      val (g, clients) = tabs(() => {
        val c = new Clients
        c.rebuild()
        c.activeEvery(0.05)(c.rebuild())
        c
      })
      try {
        val builds = fx(clients.builds)
        val live = fx(Component.liveNow)
        // sixty periods behind
        Thread.sleep(3000)
        fx(clients.builds) shouldBe builds
        fx(Component.liveNow) shouldBe live
        // in front: built again at once, read in the turn that brought it there (a turn later is a period later where
        // this thread was held up 50 ms in between, and the poll after it had run too), and on every period after
        fx {
          g.open("clients")
          clients.builds
        } shouldBe builds + 1
        eventually(clients.builds >= builds + 3) shouldBe true
      } finally cleared()
    }

    "measure and lay out nothing it builds behind with a timer of its own, and show the last of it in one pass" in {
      var running = true
      val (g, clients) = tabs(() => {
        val c = new Clients
        c.rebuild()
        def poll(): Unit = Platform.after(0.05, () => if (running) {
          c.rebuild()
          poll()
        })
        poll()
        c
      })
      try {
        var reads = 0
        fx(MeasuredFeature.heard = Some(c => if (Activity.isResting(c)) reads += 1))
        val placed = fx {
          var n = 0
          clients.children().foreach(_ => n += 1)
          n
        }
        placed shouldBe 12
        val builds = fx(clients.builds)
        eventually(clients.builds >= builds + 20) shouldBe true
        // built behind, taken apart behind, and nothing of it read or placed
        fx(reads) shouldBe 0
        fx(Activity.isResting(clients.children().head)) shouldBe true
        fx(clients.children().head.position.top()) shouldBe 0.0
        fx(clients.children()(1).position.top()) shouldBe 0.0
        fx {
          running = false
          MeasuredFeature.heard = None
        }
        fx(g.open("clients"))
        val last = fx(clients.builds)
        fx(clients.children().map(b => b.childComponents(1).asInstanceOf[TextView].content()).distinct) shouldBe
          Vector("connected, poll " + last)
        val tops = fx(clients.children().map(_.position.top()))
        tops.distinct.size shouldBe 12
        tops shouldBe tops.sorted
        fx(clients.children().map(_.size.height()).forall(_ > 20.0)) shouldBe true
      } finally {
        fx(MeasuredFeature.heard = None)
        running = false
        cleared()
      }
    }
  }
}
