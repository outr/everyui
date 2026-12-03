package everyui.qt

import everyui.render.{Nodes, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Voidcraft's window while an agent works (2026-12-01, its desktop app at about 74 % of a core): a photo filling the
  * window under translucent rounded panels, a 12 px glyph turning on a 14 px disc over a rail tile ("An agent is working
  * here"), a 130 by 28 badge with a glyph turning in it, the agent's face ringed by a busy ring 40 across turning, and a
  * pill in the transcript's far corner with a glyph turning. Read from the layer's own count (`eui_audit_report`), never
  * the clock: everything that moves steps on one clock 30 times a second, the ring included (a ring past 24 points ran
  * the clock at 60 for the whole window, and in a window composed through the RHI every frame composes the whole window
  * again); the window and the photo repaint no more than the marks' squares and the ring's turned reach a step; and with
  * nothing moving nothing wakes: no frames, no ticks, no paints. Under quick, the default renderer, which paints none of
  * raster's, the marks are drawn again through their layers alone, within the same reach, and nothing is made again. */
class QtAgentWorkSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]
  private def box(x: Double, y: Double, w: Double, h: Double, colour: String = "", radius: Double = 0.0,
                  clips: Boolean = false): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    if (colour.nonEmpty) n.setBackgroundColor(colour)
    if (radius > 0.0) n.setRadius(radius)
    if (clips) n.setBoxClip(true, w, h)
    made += n
    n
  }
  private def words(text: String, x: Double, y: Double, points: Double): RenderNode = {
    val n = Nodes.text()
    n.setText(text)
    n.setFontSize(points)
    n.setColor("#e8eaf0")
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
  /** A photo-like picture, `w` by `h`: a 24-bit BMP of smooth colour with grain, in a file of its own. */
  private def photo(w: Int, h: Int): String = {
    val row = w * 3
    val bytes = new Array[Byte](54 + row * h)
    def int(at: Int, v: Int): Unit = (0 until 4).foreach(i => bytes(at + i) = ((v >> (8 * i)) & 0xff).toByte)
    bytes(0) = 'B'
    bytes(1) = 'M'
    int(2, bytes.length)
    int(10, 54)
    int(14, 40)
    int(18, w)
    int(22, h)
    bytes(26) = 1
    bytes(28) = 24
    int(34, row * h)
    var seed = 4242
    for (y <- 0 until h; x <- 0 until w) {
      seed = seed * 1103515245 + 12345
      val grain = (seed >>> 16) & 15
      val at = 54 + y * row + x * 3
      bytes(at) = (50 + x * 110 / w + grain).toByte
      bytes(at + 1) = (40 + y * 80 / h + grain).toByte
      bytes(at + 2) = (30 + (x + y) * 70 / (w + h) + grain).toByte
    }
    val file = java.io.File.createTempFile("everyui-agentwork", ".bmp")
    file.deleteOnExit()
    java.nio.file.Files.write(file.toPath, bytes)
    "file://" + file.getAbsolutePath
  }

  // the window: what turns, and the photo under it all
  private var page: RenderNode = null
  private var picture: RenderNode = null
  private var marks: List[RenderNode] = Nil
  private def build(): Unit = {
    val turning = scala.collection.mutable.ListBuffer.empty[RenderNode]
    page = box(0, 0, 1100, 700, "#0b1020")
    picture = Nodes.image(photo(1400, 900), 1100, 700)
    picture.setOpacity(0.6)
    made += picture
    page.append(picture)
    // the rail, its first tile with the working mark over its corner
    val rail = box(0, 0, 52, 700, "#10182090")
    for (i <- 0 until 8) {
      val tile = box(8, 12 + i * 46, 36, 36, "#ffffff30", radius = 10)
      tile.append(words(('A' + i).toChar.toString, 12, 8, 15))
      if (i == 0) {
        val here = box(27, -4, 14, 14, "#ffffff", radius = 7, clips = true)
        here.setTooltip("An agent is working here")
        val glyph = words("C", 1, 0, 11)
        here.append(glyph)
        turning += glyph
        tile.append(here)
      }
      rail.append(tile)
    }
    page.append(rail)
    // the conversations, a rounded translucent panel
    val list = box(60, 8, 280, 684, "#182030c0", radius = 12, clips = true)
    for (i <- 0 until 14) {
      val row = box(8, 8 + i * 48, 264, 44, if (i == 0) "#ffffff22" else "", radius = 8)
      row.append(words("Conversation " + (i + 1), 46, 5, 13))
      row.append(words("The last thing said in it", 46, 24, 11))
      list.append(row)
    }
    page.append(list)
    // the transcript, a rounded translucent panel: paragraphs, the agent at work (its face ringed, its badge turning) and
    // the pill in its far corner
    val card = box(348, 8, 744, 684, "#182030b0", radius = 12, clips = true)
    for (i <- 0 until 10)
      card.append(words("A paragraph of the agent's reply, line " + (i + 1) + ", that stands still while it works.", 20,
        20 + i * 28, 14))
    val face = box(20, 320, 32, 32, "#6a5acd", radius = 16)
    val ring = box(16, 316, 40, 40, radius = 20)
    ring.setBorder(2.0, "#7aa2ff")
    val half = box(0, 0, 40, 20, clips = true)
    val lit = box(0, 0, 40, 40, radius = 20)
    lit.setBorder(2.0, "#ffffff")
    half.append(lit)
    ring.append(half)
    turning += ring
    card.append(face)
    card.append(ring)
    card.append(words("Claire", 64, 322, 12.5))
    val badge = box(64, 344, 130, 28, "#ffffff30", radius = 14, clips = true)
    val badgeGlyph = words("C", 10, 7, 11)
    badge.append(badgeGlyph)
    badge.append(words("Working · 12s", 30, 6, 12))
    turning += badgeGlyph
    card.append(badge)
    val jump = box(564, 636, 160, 32, "#ffffff30", radius = 16, clips = true)
    val jumpGlyph = words("C", 10, 8, 12)
    jump.append(jumpGlyph)
    jump.append(words("Jump to message", 30, 8, 12))
    turning += jumpGlyph
    card.append(jump)
    page.append(card)
    QtLayerSpec.rootNode.append(page)
    marks = turning.toList
  }
  private def move(on: Boolean): Unit = marks.foreach(m => Abi.eui_motion(m.sg, if (on) spin else ""))

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 1100, 700, 1)
    Abi.eui_audit(1)
    build()
    move(true)
  }
  override def afterAll(): Unit = {
    move(false)
    Abi.eui_audit(0)
    page.remove()
    made.foreach(_.dispose())
    Abi.eui_window(0L, 800, 600, 1)
  }

  "A window over a photo while an agent works" should {
    "step everything that moves on one clock 30 times a second, its busy ring 40 across too" in {
      val (totals, events) = report(2000.0)
      withClue(totals + "\n" + events.mkString("\n")) {
        totals should include("motions 4 running")
        // the clock's period read from the layer, and its ticks counted (fewer on a loaded machine, never more)
        totals should include("every 33 ms")
        number(totals, "on ([0-9.]+) ticks/s") should (be > 0.0 and be < 34.0)
        number(totals, "steps ([0-9.]+)/s") should (be > 0.0 and be < 4 * 34.0)
      }
    }

    "wake for what moves and no more: a tick a step, and the effects of the marks alone" in {
      val (totals, events) = report(2000.0)
      withClue(totals + "\n" + events.mkString("\n")) {
        // the clock's ticks, each a wakeup, a paint and a frame: at most 30 a second
        number(totals, "on ([0-9.]+) ticks/s") should (be > 0.0 and be < 34.0)
        // each step draws through its effect each mark (four), each rounded box a mark reaches past the corners of (the
        // disc, the badge and the pill) and the box that cuts the ring to its lit half: eight at most
        number(totals, "effects ([0-9.]+)/s") should be < 8 * 34.0
      }
    }

    "repaint the photo and the panels only under the marks and the ring's turned reach, each step (raster)" in {
      assume(QtOnDisplay.renderer == "raster", "raster's painting is counted here; the quick renderer paints none of it")
      val (totals, events) = report(2000.0)
      val ticks = number(totals, "on ([0-9.]+) ticks/s")
      // three glyphs (under 24 px square each, smoothed edges and all) and the ring turned (as far as its corners reach,
      // 40 times the square root of 2 and a pixel each side: under 60 px square)
      val budget = ticks * (3 * 24.0 * 24.0 + 60.0 * 60.0)
      withClue(totals + "\n" + events.mkString("\n")) {
        number(totals, "window painted ([0-9]+) px/s") should (be > 0.0 and be < budget)
        // the panels drawn offscreen only under the marks too
        number(totals, "drawing ([0-9]+) px/s") should be < budget
      }
    }

    "draw again no more than the marks and the ring's turned reach, each step, and make nothing (quick)" in {
      assume(QtOnDisplay.renderer == "quick", "the quick renderer's own work is counted here; raster does none of it")
      val (totals, events) = report(2000.0)
      val ticks = number(totals, "on ([0-9.]+) ticks/s")
      // the screen's pixels to each of the window's, squared: a layer's pixels are the screen's
      val area = math.pow(sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0), 2)
      // the same reach as raster's, in all over the report's two seconds (quick's counts are totals, not rates): the
      // three glyphs and the ring are each drawn through a layer of their own (a small thing turned), nothing else is
      val budget = 2.0 * ticks * (3 * 24.0 * 24.0 + 60.0 * 60.0) * area
      withClue(totals + "\n" + events.mkString("\n")) {
        number(totals, "quick drew ([0-9]+) frames") should be > 0.0
        number(totals, "layers of ([0-9]+) px") should (be > 0.0 and be < budget)
        // a turn is the item's transform: no item's nodes made again, no picture made into a texture
        number(totals, "drew ([0-9]+) items again") shouldBe 0.0
        number(totals, "made ([0-9]+) textures") shouldBe 0.0
      }
    }

    "do nothing with nothing moving: no frames, no ticks, no paints" in {
      move(false)
      try {
        val (totals, events) = report(3000.0)
        withClue(totals + "\n" + events.mkString("\n")) {
          number(totals, "frames ([0-9.]+)/s") shouldBe 0.0
          totals should include("on 0.0 ticks/s")
          totals should include("window painted 0 px/s")
          totals should include("motions 0 running, 0 paused")
          // (timers are left out: in a process shared with other suites, theirs fire, as an app's own would)
          events.filter(e => e.contains(" paint ") || e.contains("update request") ||
            e.contains("timer QTimer motions")) shouldBe Nil
        }
      } finally move(true)
    }
  }
}
