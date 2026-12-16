package everyui.qt

import everyui.render.{Nodes, Platform, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Endless small motions, as a desktop app's busy marks are, cost what they draw and no more: a window like Voidcraft's,
  * a rounded panel of rows three of which hold a turning glyph, and six tiles each with a turning glyph on a small
  * rounded disc. Read from the layer's own count (`eui_audit_report`), not the clock: every motion steps on one clock at
  * 30 a second, the window repaints no more than each glyph's own square, and what the rounded boxes draw again offscreen
  * is that square too, not the whole panel (which, drawn again each step at the screen's rate through its effect, cost
  * Voidcraft a core). What each step leaves on the screen is what a whole repaint draws, at the app's own size and 1.25,
  * 1.75 and 2 times larger. A large motion (past 48 points), or one moving across, steps at 60. */
class QtSpinSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]
  private def box(x: Double, y: Double, w: Double, h: Double, colour: String = ""): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    if (colour.nonEmpty) n.setBackgroundColor(colour)
    made += n
    n
  }
  private def words(text: String, x: Double, y: Double, points: Double): RenderNode = {
    val n = Nodes.text()
    n.setText(text)
    n.setFontSize(points)
    n.setColor("#202020")
    n.setX(x)
    n.setY(y)
    made += n
    n
  }
  private val spin = "rotation 1 0 0:0:0 1:6.283:0"

  /** The layer's report over `ms` of its loop, after a settling pump of its own: its first line, and the events. */
  private def report(ms: Double): (String, List[String]) = {
    Abi.eui_test_pump(300.0)
    Abi.eui_audit_report()
    Abi.eui_test_pump(ms)
    val lines = Abi.eui_audit_report().split('\n').toList.filter(_.nonEmpty)
    (lines.head, lines.tail)
  }
  private def number(line: String, pattern: String): Double =
    pattern.r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)

  // the window: a panel of rows, three with a glyph turning, and six tiles with a glyph turning on a disc
  private var glyphs: List[RenderNode] = Nil
  private var page: RenderNode = null
  private def build(): Unit = {
    page = box(0, 0, 800, 600, "#f4f4f4")
    val panel = box(80, 10, 280, 580, "#ffffff")
    panel.setRadius(12)
    panel.setBoxClip(true, 280, 580)
    val turning = scala.collection.mutable.ListBuffer.empty[RenderNode]
    for (i <- 0 until 12) {
      val row = box(8, 8 + i * 44, 264, 40, if (i == 0) "#e0e6f0" else "")
      row.setRadius(8)
      if (i == 0) row.setBoxClip(true, 264, 40)
      row.append(words("Conversation " + (i + 1), 30, 4, 13))
      row.append(words("The last thing said in it", 30, 21, 11))
      if (i < 3) {
        val g = words("C", 10, 14, 12)
        row.append(g)
        turning += g
      }
      panel.append(row)
    }
    page.append(panel)
    for (i <- 0 until 6) {
      val tile = box(10, 12 + i * 50, 40, 40, "#d8dce4")
      tile.setRadius(10)
      val disc = box(26, 26, 17, 17, "#ffffff")
      disc.setRadius(8.5)
      disc.setBoxClip(true, 17, 17)
      val g = words("C", 2, 1, 13)
      disc.append(g)
      tile.append(disc)
      page.append(tile)
      turning += g
    }
    QtLayerSpec.rootNode.append(page)
    glyphs = turning.toList
    glyphs.foreach(g => Abi.eui_motion(g.sg, spin))
  }

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 800, 600, 1)
    Abi.eui_audit(1)
    build()
  }
  override def afterAll(): Unit = {
    glyphs.foreach(g => Abi.eui_motion(g.sg, ""))
    Abi.eui_audit(0)
    Platform.setUiScale(1.0)
    made.foreach(_.dispose())
    Abi.eui_window(0L, 0, 0, 0)
  }

  "Small endless motions" should {
    "step on one clock, 30 times a second" in {
      val (totals, _) = report(2000.0)
      totals should include("motions 9 running")
      // (the clock's period read from the layer, not the count of ticks, which a loaded machine makes fewer)
      totals should include("every 33 ms")
      number(totals, "on ([0-9.]+) ticks/s") should (be > 0.0 and be < 34.0)
      number(totals, "steps ([0-9.]+)/s") should (be > 0.0 and be < 9 * 34.0)
    }

    "repaint only their own squares, and draw the rounded boxes again only under them" in {
      // (what raster paints: the quick renderer draws each frame whole on the GPU, and paints nothing of raster's)
      assume(QtOnDisplay.renderer == "raster", "raster's painting is counted here")
      val (totals, _) = report(2000.0)
      val steps = number(totals, "steps ([0-9.]+)/s") / 9.0
      // a glyph 13 px across turning, with what is smoothed at its edges: under 24 px square a step each
      val budget = 9 * steps * 24.0 * 24.0
      withClue(totals) {
        number(totals, "window painted ([0-9]+) px/s") should (be > 0.0 and be < budget)
        // what the boxes it is in drew again offscreen: the panel (280 by 580) and the discs under the glyphs alone
        number(totals, "drawing ([0-9]+) px/s") should be < budget
      }
    }

    "under the quick renderer, turn as pictures made once, drawing again only the small discs they turn on" in {
      // (the quick renderer's own work: a frame is drawn whole on the GPU, so a step costs what it brings up to date,
      // makes into textures and draws again apart)
      assume(QtOnDisplay.renderer == "quick", "the quick renderer's own work is counted here")
      val (totals, _) = report(2000.0)
      val steps = number(totals, "steps ([0-9.]+)/s") * 2.0
      val area = math.pow(sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0), 2)
      withClue(totals) {
        steps should be > 0.0
        // a frame for each tick at most, and each step moves its own glyph's item alone
        number(totals, "quick drew ([0-9]+) frames") should (be > 0.0 and be <= number(totals, "on ([0-9.]+) ticks/s") * 2.0 + 4.0)
        number(totals, "synced ([0-9]+) nodes") should be <= steps * 1.2 + 10.0
        // the glyphs' words made into textures once, before: none a step
        number(totals, "made ([0-9]+) textures") shouldBe 0.0
        // the six 17 px discs the tiles' glyphs turn on, which cut them, drawn again apart a step: not the panel
        number(totals, "layers of ([0-9]+) px") should be < steps * 24.0 * 24.0 * area
      }
    }

    "leave on the screen what a whole repaint draws, at the app's size and larger" in {
      for (zoom <- List(1.0, 1.25, 1.75, 2.0)) {
        Platform.setUiScale(zoom)
        for (at <- List(130.0, 170.0, 230.0)) {
          Abi.eui_test_pump(at)
          val (shown, sw) = picture(Abi.eui_test_screen)
          val (whole, ww) = picture(Abi.eui_screenshot)
          // (should they differ in size, the window as it was then: where, how large and whether shown, and the layer's
          // report of its loop, which says whether the motions ran)
          if (sw != ww)
            fail(s"at $zoom times, $at ms on, the screen $sw wide and a whole repaint $ww; the window ${window()}; " +
              Abi.eui_audit_report().takeWhile(_ != '\n'))
          val apart = shown.indices.count(i => differs(shown(i), whole(i)))
          withClue(s"at $zoom times, $at ms on: ") { apart shouldBe 0 }
        }
      }
      Platform.setUiScale(1.0)
    }

    "step a large motion, and one moving across, at 60" in {
      val big = box(500, 300, 64, 64, "#3366cc")
      val across = box(500, 400, 16, 16, "#cc3366")
      page.append(big)
      page.append(across)
      glyphs.foreach(g => Abi.eui_motion(g.sg, ""))
      Abi.eui_motion(big.sg, spin)
      Abi.eui_motion(across.sg, "position 1 0 0:0:0 1:100:0")
      try {
        val (totals, _) = report(2000.0)
        totals should include("motions 2 running")
        totals should include("every 16 ms")
        number(totals, "steps ([0-9.]+)/s") should (be > 0.0 and be < 2 * 66.0)
      } finally {
        Abi.eui_motion(big.sg, "")
        Abi.eui_motion(across.sg, "")
        glyphs.foreach(g => Abi.eui_motion(g.sg, spin))
      }
    }
  }

  // window 0's place, size and whether it is shown, as the layer has them
  private def window(): String = {
    val at = new Array[Int](5)
    Abi.eui_window_geometry(0L, at)
    s"at ${at(0)},${at(1)} ${at(2)} by ${at(3)}, shown ${at(4)}"
  }
  // a picture of the window, its pixels ARGB and its width
  private def picture(take: String => Int): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-spin", ".png")
    try {
      take(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }
  // two pixels apart by more than rounding: a channel more than 2 off
  private def differs(a: Int, b: Int): Boolean =
    (0 until 32 by 8).exists(s => math.abs(((a >> s) & 0xff) - ((b >> s) & 0xff)) > 2)
}
