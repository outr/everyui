package everyui.qt

import everyui.component.Container
import everyui.kit.Spinner
import everyui.render.{Nodes, Platform, RenderNode}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A window like Voidcraft's costs what changes in it and no more: a photo over the whole window faded to the theme's
  * surface opacity, and over it rounded, translucent panels (a rail of tiles, a list of conversations, a tab bar and a
  * transcript of paragraphs with a working row, a tooltip), with ten small glyphs turning about it, and a switch that
  * puts other content in the main panel. Read from the layer's own count (`eui_audit_report`: the pixels the window
  * painted, and those drawn offscreen, in all), never the clock: a change in a small node paints its own square and draws
  * nothing offscreen, however many rounded boxes it is in; the photo is drawn faded from the picture scaled once to the
  * screen's pixels, never offscreen; the glyphs turning in ten places draw offscreen only round themselves (the box
  * round them all, nearly the window, was drawn offscreen at each step); a switch draws offscreen only the rounded
  * boxes' corners; and what is left on the screen is what a whole repaint draws. Nothing is painted or set moving for
  * what is in no window. */
class QtPaintSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]
  // each rounded box, its place in the window (`in`: where the box it is in is), its radius, and how far round its
  // corners a box drawn square differs from it (its shadow's reach too)
  private case class Rounded(node: RenderNode, x: Double, y: Double, w: Double, h: Double, radius: Double, reach: Double)
  private val rounded = scala.collection.mutable.ListBuffer.empty[Rounded]
  private def box(x: Double, y: Double, w: Double, h: Double, colour: String = "", radius: Double = 0.0,
                  clips: Boolean = false, in: (Double, Double) = (0.0, 0.0)): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    if (colour.nonEmpty) n.setBackgroundColor(colour)
    if (radius > 0.0) n.setRadius(radius)
    if (clips) n.setBoxClip(true, w, h)
    if (radius > 0.0) rounded += Rounded(n, in._1 + x, in._2 + y, w, h, radius, radius + 2.0)
    made += n
    n
  }
  private def words(text: String, x: Double, y: Double, points: Double, width: Double = 0.0): RenderNode = {
    val n = Nodes.text()
    n.setText(text)
    n.setFontSize(points)
    n.setColor("#e8eaf0")
    n.setX(x)
    n.setY(y)
    if (width > 0.0) {
      n.setWhiteSpace("normal")
      n.setWidth(width)
    }
    made += n
    n
  }
  private val spin = "rotation 1 0 0:0:0 1:6.283:0"

  /** What raster paints, which these count: the quick renderer draws each frame whole on the GPU and paints nothing of
    * raster's (its own costs are its own spec's). */
  private def rasters(): Unit =
    assume(QtOnDisplay.renderer == "raster", "raster's painting is counted here; the quick renderer paints none of it")

  /** The layer's report over `ms` of its loop, after a settling pump of its own: its first line. */
  private def report(ms: Double)(change: => Unit = ()): String = {
    Abi.eui_test_pump(300.0)
    Abi.eui_audit_report()
    change
    Abi.eui_test_pump(ms)
    Abi.eui_audit_report().split('\n').head
  }
  private def number(line: String, pattern: String): Double =
    pattern.r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)
  private def painted(line: String): Double = number(line, "in all ([0-9]+) px painted")
  private def offscreen(line: String): Double = number(line, "([0-9]+) px drawn offscreen")
  private def scaled(line: String): Double = number(line, "([0-9]+) pictures scaled")
  private def paintingMs(line: String): Double = number(line, "([0-9.]+) ms painting")

  /** What the quick renderer does, which these count (raster does none of it): a frame is drawn whole on the GPU, so
    * what it costs is what it brings up to date, the pictures it makes into textures, and the layers it draws again. */
  private def quick(): Unit =
    assume(QtOnDisplay.renderer == "quick", "the quick renderer's own work is counted here; raster does none of it")
  private def frames(line: String): Double = number(line, "quick drew ([0-9]+) frames")
  private def synced(line: String): Double = number(line, "synced ([0-9]+) nodes")
  private def textures(line: String): Double = number(line, "made ([0-9]+) textures")
  private def texturePixels(line: String): Double = number(line, "textures of ([0-9]+) px")
  private def layerPixels(line: String): Double = number(line, "layers of ([0-9]+) px")
  // the screen's pixels to each of the window's, squared: a texture's pixels are the screen's
  private val area = math.pow(sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0), 2)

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
    var seed = 12345
    for (y <- 0 until h; x <- 0 until w) {
      seed = seed * 1103515245 + 12345
      val grain = (seed >>> 16) & 15
      val at = 54 + y * row + x * 3
      bytes(at) = (60 + x * 120 / w + grain).toByte
      bytes(at + 1) = (30 + y * 90 / h + grain).toByte
      bytes(at + 2) = (20 + (x + y) * 60 / (w + h) + grain).toByte
    }
    val file = java.io.File.createTempFile("everyui-paint", ".bmp")
    file.deleteOnExit()
    java.nio.file.Files.write(file.toPath, bytes)
    "file://" + file.getAbsolutePath
  }

  // the window, as Voidcraft's: its turning glyphs, the main panel, what the switch puts in it, and nodes to change
  private var page: RenderNode = null
  private var main: RenderNode = null
  private var glyphs: List[RenderNode] = Nil       // those outside the main panel
  private var mainGlyphs: List[RenderNode] = Nil   // and those in it
  private var shownContent: List[RenderNode] = Nil
  private var message: RenderNode = null
  private var tip: RenderNode = null
  private var word: RenderNode = null

  private def turning(x: Double, y: Double, into: RenderNode, list: scala.collection.mutable.ListBuffer[RenderNode]): Unit = {
    val g = words("C", x, y, 13.0)
    into.append(g)
    list += g
  }

  /** The main panel's content: a tab bar, a transcript of paragraphs in rounded bubbles, and a working row. */
  private def content(variant: Int, list: scala.collection.mutable.ListBuffer[RenderNode]): List[RenderNode] = {
    val bar = box(8, 8, 760, 32, clips = true)
    for (i <- 0 until 6) {
      val tab = box(4 + i * 124, 2, 118, 28, "#ffffff22", radius = 8, in = (326.0, 52.0))
      tab.append(words("Workspace " + (i + 1) + (if (variant > 0) "·" + variant else ""), 26, 6, 12))
      if (i < 2) turning(8, 7, tab, list)
      bar.append(tab)
    }
    val transcript = box(8, 48, 760, 560, clips = true)
    val said = "The quick brown fox jumps over the lazy dog, and goes on through the hedge into the next field " +
      "where the long grass hides it from the farmer's eyes until the evening comes."
    for (i <- 0 until 5) {
      val bubble = box(20, 10 + i * 108, 700, 100, "#20304088", radius = 12, clips = true, in = (326.0, 92.0))
      val title = words("Message " + (i + 1 + variant * 5), 14, 8, 13)
      if (i == 2) message = title
      bubble.append(title)
      for (k <- 0 until 2) bubble.append(words(said, 14, 30 + k * 32, 12, 670))
      if (i == 3) turning(680, 8, bubble, list)
      transcript.append(bubble)
    }
    val working = box(8, 616, 300, 28)
    turning(6, 6, working, list)
    working.append(words("Working…", 28, 6, 12))
    List(bar, transcript, working)
  }

  private def build(): Unit = {
    val list = scala.collection.mutable.ListBuffer.empty[RenderNode]
    page = box(0, 0, 1100, 700, "#0b1020")
    // the photo over the whole window, faded to the surface opacity, as Backdrop draws it
    val backdrop = box(0, 0, 1100, 700, clips = true)
    backdrop.setOpacity(0.6)
    val picture = Nodes.image(photo(1600, 1000), 1100, 760)
    picture.setY(-30.0)
    made += picture
    backdrop.append(picture)
    page.append(backdrop)
    page.append(box(0, 0, 1100, 40, "#10182066"))
    val rail = box(0, 40, 56, 660, "#10182080")
    for (i <- 0 until 8) {
      val tile = box(8, 8 + i * 50, 40, 40, "#ffffff30", radius = 10, in = (0.0, 40.0))
      val disc = box(26, 26, 17, 17, "#ffffff", radius = 8.5, clips = true, in = (8.0, 48.0 + i * 50))
      if (i < 3) turning(2, 1, disc, list)
      tile.append(disc)
      rail.append(tile)
    }
    page.append(rail)
    val sidebar = box(60, 44, 250, 650, "#18203099", radius = 12, clips = true)
    for (i <- 0 until 14) {
      val row = box(8, 8 + i * 44, 234, 40, if (i == 0) "#ffffff22" else "", radius = 8, in = (60.0, 44.0))
      row.append(words("Conversation " + (i + 1), 30, 4, 13))
      row.append(words("The last thing said in it", 30, 21, 11))
      if (i == 2) turning(8, 12, row, list)
      sidebar.append(row)
    }
    page.append(sidebar)
    main = box(318, 44, 776, 650, "#18203099", radius = 12, clips = true)
    val inMain = scala.collection.mutable.ListBuffer.empty[RenderNode]
    shownContent = content(0, inMain)
    shownContent.foreach(main.append)
    mainGlyphs = inMain.toList
    page.append(main)
    tip = box(700, 300, 220, 60, "#202838f0", radius = 8)
    tip.setShadow(0, 4, 12, "#00000080")
    rounded(rounded.size - 1) = rounded.last.copy(reach = 8 + 2 + 4 + 24)
    word = words("A tooltip's words", 12, 10, 12)
    tip.append(word)
    page.append(tip)
    QtLayerSpec.rootNode.append(page)
    glyphs = list.toList
  }
  private def move(on: Boolean): Unit = (glyphs ++ mainGlyphs).foreach(g => Abi.eui_motion(g.sg, if (on) spin else ""))

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 1100, 700, 1)
    Abi.eui_audit(1)
    build()
    Abi.eui_test_pump(300.0)
  }
  override def afterAll(): Unit = {
    move(false)
    Abi.eui_audit(0)
    Platform.setUiScale(1.0)
    page.remove()
    made.foreach(_.dispose())
    Abi.eui_window(0L, 800, 600, 1)
  }

  // a picture of the window, its pixels ARGB and its width
  private def picture(take: String => Int): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-paint", ".png")
    try {
      take(file.getAbsolutePath) shouldBe 0
      val size = new Array[Int](2)
      (Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size), size(0))
    } finally file.delete()
  }
  // two pixels apart by more than rounding: a channel more than 2 off
  private def differs(a: Int, b: Int): Boolean = (0 until 32 by 8).exists(s => math.abs(((a >> s) & 0xff) - ((b >> s) & 0xff)) > 2)
  // the window's pixels on the screen, and as a whole repaint draws them: how many differ by more than rounding
  private def apart(): Int = {
    val (shown, _) = picture(Abi.eui_test_screen)
    val (whole, _) = picture(Abi.eui_screenshot)
    shown.length shouldBe whole.length
    shown.indices.count(i => differs(shown(i), whole(i)))
  }

  // a switch: the main panel's content replaced by another's, as a workspace's views are; the glyphs in it with it
  private var variant = 0
  private def switch(): Unit = {
    variant += 1
    val list = scala.collection.mutable.ListBuffer.empty[RenderNode]
    val next = content(variant, list)
    shownContent.foreach(_.remove())
    shownContent = next
    next.foreach(main.append)
    mainGlyphs = list.toList
  }

  private def say(what: String): Unit =
    System.err.println("[paint] QT_SCALE_FACTOR=" + sys.env.getOrElse("QT_SCALE_FACTOR", "1") + " " + what)

  "A window over a faded photo" should {
    "draw the photo faded from its picture scaled once, nothing of it offscreen, under a change over it" in {
      rasters()
      val line = report(400.0) {
        for (i <- 0 until 5) {
          word.setText("A tooltip's words " + i)
          Abi.eui_test_pump(40.0)
        }
      }
      withClue(line) {
        painted(line) should be > 0.0
        offscreen(line) shouldBe 0.0
        scaled(line) shouldBe 0.0
      }
    }

    "paint a change in a small node near its own square, nothing offscreen, deep in rounded boxes" in {
      rasters()
      val area = message.getWidth() * message.getHeight()
      val line = report(300.0)(message.setColor("#ffcc00"))
      withClue(line + " (the words " + area + " px)") {
        painted(line) should (be > 0.0 and be < area * 1.5 + 400.0)
        offscreen(line) shouldBe 0.0
      }
    }

    "draw offscreen only round the glyphs turning about it, not the box round them all" in {
      rasters()
      move(true)
      try {
        val line = report(1500.0)()
        val steps = number(line, "steps ([0-9.]+)/s") * 1.5
        say("ten glyphs turning: " + line)
        // a glyph 13 px across turning, with what is smoothed at its edges: under 24 px square a step each, drawn
        // offscreen where it is on a rounded disc or at a panel's edge, not under the photo or in a panel's middle
        withClue(line) {
          steps should be > 0.0
          painted(line) should be < steps * 32.0 * 32.0
          offscreen(line) should be < steps * 24.0 * 24.0
        }
      } finally move(false)
    }

    "draw offscreen only the rounded boxes' corners as its main panel's content is switched" in {
      rasters()
      val line = report(300.0)(switch())
      // the main panel and its five bubbles, rounded 12: four corners each, under 14 px square
      val corners = 6 * 4 * 14.0 * 14.0
      say("a switch: " + line)
      withClue(line) {
        painted(line) should (be >= 760.0 * 600.0 and be < 1100.0 * 700.0)
        offscreen(line) should be < corners * 4
      }
    }

    "leave on the screen what a whole repaint draws, at the app's size and larger" in {
      for (zoom <- List(1.0, 1.25, 2.0)) {
        Platform.setUiScale(zoom)
        Abi.eui_test_pump(200.0)
        switch()
        word.setText("A tooltip at " + zoom)
        Abi.eui_test_pump(200.0)
        withClue(s"at $zoom times: ") { apart() shouldBe 0 }
      }
      Platform.setUiScale(1.0)
    }

    "cost the quick renderer nothing at rest: no frame drawn, nothing synced, made or drawn again" in {
      quick()
      // (once the window has drawn what was last changed: a frame of the app drawn at another size, the case before
      // this one's last change, takes llvmpipe more than the report's own settling at times)
      var settled = 0
      while (settled < 20 && frames(report(200.0)()) > 0) settled += 1
      val line = report(500.0)()
      withClue(line) {
        frames(line) shouldBe 0.0
        synced(line) shouldBe 0.0
        textures(line) shouldBe 0.0
        layerPixels(line) shouldBe 0.0
      }
    }

    "draw words changed over the photo under the quick renderer as their own texture, no layer drawn again" in {
      quick()
      var widest = 0.0
      val line = report(400.0) {
        for (i <- 0 until 5) {
          word.setText("A tooltip's words " + i)
          widest = math.max(widest, word.getWidth() * word.getHeight())
          Abi.eui_test_pump(40.0)
        }
      }
      say("words changed, quick: " + line)
      withClue(line + " (the words " + widest + " px)") {
        frames(line) should be > 0.0
        textures(line) should (be > 0.0 and be <= 5.0)
        // a picture of the words, on the screen's pixels and a pixel round them
        texturePixels(line) should be < 5 * (widest * 1.5 + 400.0) * area
        synced(line) should be <= 5.0 * 4
        layerPixels(line) shouldBe 0.0
      }
    }

    "draw a change deep in rounded boxes under the quick renderer as its own texture alone" in {
      quick()
      val words = message.getWidth() * message.getHeight()
      val line = report(300.0)(message.setColor("#80ffcc"))
      withClue(line + " (the words " + words + " px)") {
        textures(line) shouldBe 1.0
        texturePixels(line) should be < (words * 1.5 + 400.0) * area
        synced(line) should be <= 4.0
        layerPixels(line) shouldBe 0.0
      }
    }

    "turn the glyphs under the quick renderer as pictures made once, drawing again only the discs they turn in" in {
      quick()
      move(true)
      try {
        val line = report(1500.0)()
        val steps = number(line, "steps ([0-9.]+)/s") * 1.5
        say("ten glyphs turning, quick: " + line)
        withClue(line) {
          steps should be > 0.0
          frames(line) should be > 0.0
          // a step moves its glyph's item alone; nothing is made again, and what is drawn again apart is the small
          // discs three of them turn on (17 px square), as raster draws offscreen under the glyphs alone
          synced(line) should be <= steps * 1.5 + 10.0
          textures(line) shouldBe 0.0
          layerPixels(line) should be < steps * 24.0 * 24.0 * area
        }
      } finally move(false)
    }

    "make under the quick renderer only the new content's pictures as its main panel's content is switched" in {
      quick()
      val line = report(300.0)(switch())
      say("a switch, quick: " + line)
      withClue(line) {
        // the new tabs', bubbles' and working row's words: pictures of less than the panel, nothing drawn apart
        textures(line) should (be > 0.0 and be < 40.0)
        texturePixels(line) should (be > 0.0 and be < 760.0 * 600.0 * area)
        layerPixels(line) shouldBe 0.0
      }
    }

    "measure a switch and the glyphs turning (the repro's numbers)" in {
      Abi.eui_test_pump(300.0)
      var ms = 0.0
      for (_ <- 0 until 10) ms += paintingMs(report(150.0)(switch()))
      move(true)
      val turning = try report(2000.0)() finally move(false)
      say(f"a switch painted in ${ms / 10}%.1f ms; glyphs turning: painting took ${number(turning, "painting took ([0-9.]+) ms/s")}%.1f ms/s, " +
        f"${offscreen(turning) / 2}%.0f px/s offscreen, ${painted(turning) / 2}%.0f px/s painted")
    }
  }

  "A rounded box" should {
    "draw what it holds as a square box draws it, but round its corners" in {
      Abi.eui_test_pump(300.0)
      val (cut, width) = picture(Abi.eui_test_screen)
      rounded.foreach(_.node.setRadius(0.0))
      Abi.eui_test_pump(300.0)
      val (square, _) = picture(Abi.eui_test_screen)
      rounded.foreach(r => r.node.setRadius(r.radius))
      Abi.eui_test_pump(300.0)
      // the window's pixels to the app's (QT_SCALE_FACTOR): those round a rounded box's corners left out
      val scale = width / 1100.0
      def nearCorner(x: Double, y: Double): Boolean = rounded.exists { r =>
        val across = x - r.x < r.reach || r.x + r.w - x < r.reach
        val down = y - r.y < r.reach || r.y + r.h - y < r.reach
        across && down && x > r.x - r.reach && x < r.x + r.w + r.reach && y > r.y - r.reach && y < r.y + r.h + r.reach
      }
      val wrong = cut.indices.filter { i =>
        differs(cut(i), square(i)) && !nearCorner((i % width) / scale, (i / width) / scale)
      }
      withClue(wrong.take(8).map(i => (i % width, i / width)).mkString(" ")) { wrong.size shouldBe 0 }
    }
  }

  "What is in no window" should {
    "set nothing moving, and paint nothing, until it is put in the window" in {
      val before = report(100.0)()
      val running = number(before, "motions ([0-9]+) running")
      val paused = number(before, "running, ([0-9]+) paused")
      val held = new Container {
        size.width @= 100.0
        size.height @= 40.0
      }
      val spinner = new Spinner(18.0)
      held.children += spinner
      val detached = report(300.0) {
        for (i <- 0 until 5) {
          held.backgroundColor @= everyui.Color.fromHex(if (i % 2 == 0) "#336699" else "#996633")
          Abi.eui_test_pump(30.0)
        }
      }
      withClue(detached) {
        number(detached, "motions ([0-9]+) running") shouldBe running
        number(detached, "running, ([0-9]+) paused") shouldBe paused
        painted(detached) shouldBe 0.0
      }
      everyui.ui.children += held
      val shown = report(300.0)()
      everyui.ui.children -= held
      val taken = report(300.0)()
      held.dispose()
      withClue(shown) { number(shown, "motions ([0-9]+) running") shouldBe running + 1 }
      withClue(taken) {
        number(taken, "motions ([0-9]+) running") shouldBe running
        number(taken, "running, ([0-9]+) paused") shouldBe paused
      }
    }
  }
}
