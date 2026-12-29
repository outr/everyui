package everyui.qt

import everyui.render.{Nodes, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window that shows something and is left alone does nothing: no frames, no timers, no paints, no motion's clock
  * ticking for a node nobody can see. The layer's own count says so (`eui_audit_report`, the idle audit's), over two
  * seconds of its loop run here (`eui_test_pump`). A call a spec before it asked for later may come in them (a toast's own
  * end, 4 s after it showed; a transcript's look at what is long out of sight, two minutes after): it comes once and is no
  * waking of an idle window's, so they are counted again without it (`quiet`), where one that asks for itself again is
  * there each time. Scala Native's threads are QtThreadsSpec's. */
class QtIdleSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]
  private def box(x: Double, y: Double, w: Double, h: Double): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    n.setBackgroundColor("#3366cc")
    made += n
    n
  }
  private val spin = "rotation 1 0 0:0:0 1:6.283:0"

  /** The layer's report over `ms` of its loop, after a settling pump of its own: its first line, and the events. Taken
    * again where a call asked for before came in them and asked for no other (fewer wait than did: `Host.timersWaiting`),
    * which can be no more times than there were calls waiting. And once more, over ten seconds, where another thread
    * asked for one (an answer that came late on a busy machine to what was begun before): what asks again is there then. */
  @scala.annotation.tailrec
  private def quiet(ms: Double, answered: Boolean = false): (String, List[String]) = {
    Abi.eui_test_pump(300.0)
    val waiting = Host.timersWaiting
    val elsewhere = Host.askedElsewhere
    Abi.eui_audit_report()
    Abi.eui_test_pump(ms)
    val lines = Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty)
    if (Host.askedElsewhere != elsewhere && !answered) {
      info("measured again: the thread \"" + Host.lastElsewhere + "\" asked for a call")
      quiet(10000.0, answered = true)
    } else if (Host.timersWaiting < waiting) quiet(ms, answered) else (lines.head, lines.tail)
  }
  /** The report once it says `motions`, looked at for as long as a busy machine needs: a window shown or hidden is so
    * only once the display server has done it, which is another process's work. And still so half a second after. */
  private def moves(motions: String): Unit = {
    Progress.patiently(30.0) {
      Abi.eui_test_pump(50.0)
      Abi.eui_audit_report().contains(motions)
    }
    quiet(500.0)._1 should include(motions)
  }
  private def rate(line: String, what: String): Double =
    (what + " ([0-9.]+)/s").r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    Abi.eui_audit(1)
  }
  override def afterAll(): Unit = {
    Abi.eui_audit(0)
    made.foreach(_.dispose())
    Abi.eui_window(0L, 0, 0, 0)
  }

  "An idle window" should {
    "wake for nothing: no frames, no timers, no paints" in {
      val panel = box(20, 20, 300, 200)
      val words = Nodes.text()
      words.setText("Nothing moves here")
      made += words
      panel.append(words)
      QtLayerSpec.rootNode.append(panel)
      val (totals, events) = quiet(2000.0)
      // (what woke it said with what failed: a timer's name, a paint's widget)
      withClue(totals + "\n" + events.mkString("\n") + "\n") {
        rate(totals, "frames") shouldBe 0.0
        rate(totals, "timers") shouldBe 0.0
        totals should include("window painted 0 px/s")
        totals should include("on 0.0 ticks/s")
      }
      // every event that woke it but one: Qt's font cache trimming itself (`QFontCache`, by its C++ class: a timer every
      // 10 s, then every 5 minutes, while the font engines it keeps cost more than 4 MB, as text drawn at several sizes
      // makes them). Every Qt app has it, it is bounded, and its limits are Qt's private API (DESIGN.md: "The idle
      // window"); allowed by that identity alone, so any other timer, a plain QObject's among them, still fails
      events.filter(e => e.contains(" paint ") || e.contains("update request") || e.contains("timer "))
        .filterNot(_.endsWith(" timer QObject (10QFontCache)")) shouldBe Nil
    }

    "keep nothing in Qt's pixmap cache, whose housekeeping timer would wake it every 10 to 30 seconds for minutes" in {
      // what a style drew through it before (a menu, a dialog, any spec run before this one) started that timer, which
      // fell inside the two seconds above now and then
      Abi.eui_test_pixmap_cache() shouldBe 0
    }

    "keep no clock for a motion scrolled out of its box's view, and run it once it is back" in {
      val view = box(20, 240, 200, 100)
      view.setClip(200, 100)
      val spinner = box(10, 400, 16, 16)   // below what the box shows, as a row scrolled away
      view.append(spinner)
      QtLayerSpec.rootNode.append(view)
      Abi.eui_motion(spinner.sg, spin)
      try {
        val (away, awayEvents) = quiet(1000.0)
        away should include("motions 0 running, 1 paused")
        away should include("steps 0.0/s on 0.0 ticks/s")
        away should include("window painted 0 px/s")
        awayEvents.filter(e => e.contains("timer QTimer motions") || e.contains("update request")) shouldBe Nil

        spinner.setY(40)   // scrolled back into view
        val (back, _) = quiet(1000.0)
        back should include("motions 1 running")
        // turned, it is drawn through its effect each step (raster's EuiEffect; the quick renderer turns its item)
        if (!QtOnDisplay.quickRun) rate(back, "effects") should be > 0.0

        view.setVisible(false)
        quiet(500.0)._1 should include("motions 0 running, 1 paused")
      } finally Abi.eui_motion(spinner.sg, "")
    }

    "rest a motion while the window is hidden" in {
      val spinner = box(400, 20, 16, 16)
      QtLayerSpec.rootNode.append(spinner)
      Abi.eui_motion(spinner.sg, spin)
      try {
        moves("motions 1 running")
        Abi.eui_window(0L, 0, 0, 0)
        moves("motions 0 running, 1 paused")
        Abi.eui_window(0L, 0, 0, 1)
        moves("motions 1 running")
      } finally Abi.eui_motion(spinner.sg, "")
    }
  }
}
