package everyui.qt

import everyui.render.{Nodes, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window that shows something and is left alone does nothing: no frames, no timers, no paints, no motion's clock
  * ticking for a node nobody can see. The layer's own count says so (`eui_audit_report`, the idle audit's), over two
  * seconds of its loop run here (`eui_test_pump`). Scala Native's threads are QtThreadsSpec's. */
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

  /** The layer's report over `ms` of its loop, after a settling pump of its own: its first line, and the events. */
  private def quiet(ms: Double): (String, List[String]) = {
    Abi.eui_test_pump(300.0)
    Abi.eui_audit_report()
    Abi.eui_test_pump(ms)
    val lines = Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty)
    (lines.head, lines.tail)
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
      // (once what a spec before it left behind has run out, a few seconds at most: requests a spec made to a server that
      // never answers, ending as they are let go, came into these two seconds where the specs ran in another order; what
      // the window itself wakes for, a timer of its own, never settles, and fails below as before)
      def woke(events: List[String]): List[String] =
        events.filter(e => e.contains(" paint ") || e.contains("update request") || e.contains("timer "))
      var settled = 0
      while (settled < 15 && {
        val (t, e) = quiet(1000.0)
        rate(t, "timers") > 0.0 || rate(t, "frames") > 0.0 || woke(e).nonEmpty
      }) settled += 1
      val (totals, events) = quiet(2000.0)
      // (what woke it said with what failed: a timer's name, a paint's widget)
      withClue(totals + "\n" + events.mkString("\n") + "\n") {
        rate(totals, "frames") shouldBe 0.0
        rate(totals, "timers") shouldBe 0.0
        totals should include("window painted 0 px/s")
        totals should include("on 0.0 ticks/s")
      }
      woke(events) shouldBe Nil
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
        quiet(500.0)._1 should include("motions 1 running")
        Abi.eui_window(0L, 0, 0, 0)
        quiet(500.0)._1 should include("motions 0 running, 1 paused")
        Abi.eui_window(0L, 0, 0, 1)
        quiet(500.0)._1 should include("motions 1 running")
      } finally Abi.eui_motion(spinner.sg, "")
    }
  }
}
