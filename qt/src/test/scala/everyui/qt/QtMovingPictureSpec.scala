package everyui.qt

import everyui.file.Files
import everyui.render.{Nodes, RenderNode}
import everyui.text.TextRun
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A picture of more than one frame (an animated GIF) moves in its node, under either renderer: played by the layer while
  * the node is told to and seen, each frame decoded at the size it is drawn, as often as the file asks. A frame costs its
  * own square repainted under raster, and its own texture under quick; stopped, scrolled away, in a hidden window or
  * played through, it draws nothing and keeps no clock. Read from the layer's own count (`eui_image_moving`): each wait is
  * for frames drawn, never for a time. The GIFs are made here, each frame one colour, so the frame shown is its colour. */
class QtMovingPictureSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll with OnQtThread {
  QtLayerSpec.started

  private val colours = Vector(0xd02020, 0x20c040, 0x3050e0)
  // (made on the thread the specs drive the layer from: beforeAll)
  private var page: RenderNode = null

  /** A GIF `side` pixels square, a frame of each of `shown` (the numbers of `colours`), each `hundredths` of a second long;
    * gone round for ever for `loops` 0, once where there is none. Its pixels are written as they are, a clear code often
    * enough that every code stays 8 bits wide. */
  private def gif(side: Int, shown: Seq[Int], hundredths: Int = 3, loops: Option[Int] = Some(0)): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream
    def bytes(b: Int*): Unit = b.foreach(v => out.write(v))
    def short(v: Int): Unit = bytes(v & 0xff, v >> 8)
    out.write("GIF89a".getBytes("US-ASCII"))
    short(side)
    short(side)
    bytes(0xf6, 0, 0)   // a table of 128 colours
    for (i <- 0 until 128) {
      val c = colours.lift(i).getOrElse(0)
      bytes((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)
    }
    loops.foreach { n =>
      bytes(0x21, 0xff, 11)
      out.write("NETSCAPE2.0".getBytes("US-ASCII"))
      bytes(3, 1)
      short(n)
      bytes(0)
    }
    shown.foreach { colour =>
      bytes(0x21, 0xf9, 4, 0)
      short(hundredths)
      bytes(0, 0)
      bytes(0x2c, 0, 0, 0, 0)
      short(side)
      short(side)
      bytes(0, 7)
      val codes = Seq.fill(side * side)(colour).grouped(100).flatMap(128 +: _).toVector :+ 129
      codes.grouped(255).foreach { block =>
        bytes(block.size)
        block.foreach(v => out.write(v))
      }
      bytes(0)
    }
    bytes(0x3b)
    out.toByteArray
  }
  private def address(bytes: Array[Byte]): String =
    "data:image/gif;base64," + java.util.Base64.getEncoder.encodeToString(bytes)

  /** A picture of `source`, `side` square at `x`, `y` in `in`. */
  private def picture(source: String, x: Double, y: Double, side: Double = 40.0, in: Option[RenderNode] = None): RenderNode = {
    val n = Nodes.image(source, side, side)
    n.setX(x)
    n.setY(y)
    in.getOrElse(page).append(n)
    n
  }
  private def box(x: Double, y: Double, w: Double, h: Double): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    n
  }

  private def drew: Long = "drew (\\d+) frames".r.findFirstMatchIn(Abi.eui_image_moving()).get.group(1).toLong
  // the layer's line of the moving picture in `n`
  private case class Film(frame: Int, turn: Int, ms: Double, width: Int, height: Int, state: String)
  private def film(n: RenderNode): Option[Film] =
    ("(?m)^" + n.sg + " frame (\\d+) turn (\\d+) for (\\S+) ms at (\\d+)x(\\d+) (\\w+)$").r
      .findFirstMatchIn(Abi.eui_image_moving())
      .map(m => Film(m.group(1).toInt, m.group(2).toInt, m.group(3).toDouble, m.group(4).toInt, m.group(5).toInt, m.group(6)))
  private def reaches(what: String)(ok: => Boolean): Unit = {
    val came = Progress.pumped(30.0, 5.0)(ok)
    withClue(what + ": " + Abi.eui_image_moving()) { came shouldBe true }
  }
  private def frames(count: Int): Unit = {
    val from = drew
    reaches(count.toString + " frames") { drew >= from + count }
  }

  // the window's pixel at `x`, `y`, as it is on the screen
  private def pixel(x: Double, y: Double): Int = {
    val file = java.io.File.createTempFile("everyui-moving", ".png")
    try {
      Abi.eui_test_screen(file.getAbsolutePath) shouldBe 0
      val size = new Array[Int](2)
      val px = Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size)
      val scale = size(0) / 400.0
      px((y * scale).toInt * size(0) + (x * scale).toInt) & 0xffffff
    } finally file.delete()
  }
  private def near(a: Int, b: Int): Boolean =
    (0 until 24 by 8).forall(s => math.abs(((a >> s) & 0xff) - ((b >> s) & 0xff)) <= 3)
  private def shows(x: Double, y: Double, colour: Int): Unit = {
    var last = 0
    withClue(f"#$colour%06x at $x, $y: ") {
      Progress.pumped(10.0) {
        last = pixel(x, y)
        near(last, colour)
      } shouldBe true
    }
  }

  /** What the layer did in a second of its loop, once settled: no frame, no clock of the pictures', nothing of `n`'s. */
  private def still(n: RenderNode): Unit = {
    Abi.eui_test_pump(200.0)
    val from = drew
    Abi.eui_audit_report()
    Abi.eui_test_pump(1000.0)
    val report = Abi.eui_audit_report()
    withClue(report) {
      drew shouldBe from
      report should not include "timer QTimer pictures"
      report should not include ("paint image #" + n.sg + " ")
    }
  }

  override def beforeAll(): Unit = {
    Abi.eui_window(0L, 400, 300, 1)
    Abi.eui_audit(1)
    page = Nodes.container()
    page.setWidth(400.0)
    page.setHeight(300.0)
    page.setBackgroundColor("#000000")
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(200.0)
  }
  override def afterAll(): Unit = {
    Abi.eui_audit(0)
    page.dispose()
    Abi.eui_window(0L, 800, 600, 1)
  }

  "A moving picture" should {
    "say that it moves, and keep its first frame until it is told to play" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      try {
        var said = List.empty[Boolean]
        n.hearImageMoves(m => said = said :+ m)
        said shouldBe List(true)
        still(n)
        film(n) shouldBe Some(Film(0, 0, 0.0, 0, 0, "resting"))
        shows(40, 40, colours(0))
        n.setImageSource("/images/everyui-mark.png")
        reaches("a still one in its place") { said == List(true, false) }
        film(n) shouldBe None
      } finally n.dispose()
    }

    "play its frames in order and round again, stop at the one it shows, and go on from there" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      try {
        n.setImagePlaying(true)
        frames(7)
        n.setImagePlaying(false)
        val stopped = film(n).get
        stopped.state shouldBe "resting"
        stopped.turn should be >= 2
        shows(40, 40, colours(stopped.frame))
        still(n)
        film(n) shouldBe Some(stopped)
        val from = drew
        n.setImagePlaying(true)
        reaches("a frame more") { drew > from }
        val on = film(n).get
        // (every frame drawn since, one after another, from the one it stopped at)
        on.turn * 3 + on.frame shouldBe stopped.turn * 3 + stopped.frame + (drew - from).toInt
      } finally n.dispose()
    }

    "play once where the file asks for no more, and as often as it asks" in {
      val once = picture(address(gif(40, Seq(0, 1, 2), loops = None)), 20, 20)
      val again = picture(address(gif(40, Seq(0, 1), loops = Some(2))), 80, 20)
      try {
        once.setImagePlaying(true)
        again.setImagePlaying(true)
        reaches("both played through") { List(once, again).forall(film(_).exists(_.state == "ended")) }
        film(once).map(f => (f.frame, f.turn)) shouldBe Some((2, 0))
        film(again).map(f => (f.frame, f.turn)) shouldBe Some((1, 2))
        shows(40, 40, colours(2))
        still(once)
      } finally {
        once.dispose()
        again.dispose()
      }
    }

    "show a frame with next to no delay for a tenth of a second, as browsers do" in {
      val n = picture(address(gif(40, Seq(0, 1), hundredths = 1)), 20, 20)
      try {
        n.setImagePlaying(true)
        frames(1)
        film(n).get.ms shouldBe 100.0
      } finally n.dispose()
    }

    "be decoded no larger than it is drawn, and again at its new size as that changes, playing or not" in {
      val scale = sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0)
      def drawnAt(n: RenderNode, side: Double): Boolean =
        film(n).exists(f => math.abs(f.width - side * scale) <= 1.0 && f.width == f.height)
      val n = picture(address(gif(200, Seq(0, 1, 2))), 20, 20)
      try {
        n.setImagePlaying(true)
        frames(1)
        drawnAt(n, 40.0) shouldBe true
        n.setWidth(60.0)
        n.setHeight(60.0)
        reaches("60 across") { drawnAt(n, 60.0) }
        n.setImagePlaying(false)
        val frame = film(n).get.frame
        n.setWidth(80.0)
        n.setHeight(80.0)
        reaches("80 across, at rest") { drawnAt(n, 80.0) }
        film(n).map(f => (f.frame, f.state)) shouldBe Some((frame, "resting"))
        shows(90, 90, colours(frame))
      } finally n.dispose()
    }

    "play from a file, and from bytes held in memory" in {
      val bytes = gif(40, Seq(0, 1, 2))
      val file = java.io.File.createTempFile("everyui-moving", ".gif")
      java.nio.file.Files.write(file.toPath, bytes)
      val held = Files.source(bytes, "image/gif", inMemory = true)
      val both = List(picture("file://" + file.getAbsolutePath, 20, 20), picture(held, 80, 20))
      try {
        both.foreach(_.setImagePlaying(true))
        both.foreach(n => reaches("round once") { film(n).exists(_.turn >= 1) })
      } finally {
        both.foreach(_.dispose())
        Files.release(held)
        file.delete()
      }
    }

    "be let go whole as its node is, or another source takes its place" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      val other = picture(address(gif(40, Seq(2, 1))), 80, 20)
      n.setImagePlaying(true)
      other.setImagePlaying(true)
      frames(2)
      n.setImageSource("")
      film(n) shouldBe None
      other.dispose()
      Abi.eui_image_moving().trim should fullyMatch regex "playing 0 resting 0 drew \\d+ frames, holding 0 KB"
      still(n)
      n.dispose()
    }
  }

  "A frame" should {
    "repaint its own square alone under raster, and make its own texture alone under quick" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      try {
        n.setImagePlaying(true)
        frames(2)
        val from = drew
        Abi.eui_audit_report()
        frames(10)
        val line = Abi.eui_audit_report().split('\n').head
        // (one drawn before may be painted after, and one drawn last not yet)
        val most = (drew - from) + 1
        def number(pattern: String): Double = pattern.r.findFirstMatchIn(line).map(_.group(1).toDouble).getOrElse(-1.0)
        withClue(line) {
          if (QtOnDisplay.renderer == "raster") {
            number("in all ([0-9]+) px painted") should (be > 0.0 and be <= most * 42.0 * 42.0)
            number("([0-9]+) px drawn offscreen") shouldBe 0.0
            // (scaled where it was decoded, never as it is painted)
            number("([0-9]+) pictures scaled") shouldBe 0.0
          } else {
            val area = math.pow(sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0), 2)
            number("made ([0-9]+) textures") should (be > 0.0 and be <= most.toDouble)
            number("textures of ([0-9]+) px") should be <= most * 42.0 * 42.0 * area
            number("synced ([0-9]+) nodes") should be <= most.toDouble
          }
        }
      } finally n.dispose()
    }

    "be seen through what the picture is drawn through: a blur" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      try {
        n.setBlur(3.0)
        n.setImagePlaying(true)
        frames(4)
        n.setImagePlaying(false)
        shows(40, 40, colours(film(n).get.frame))
      } finally n.dispose()
    }
  }

  "A moving picture out of sight" should {
    "rest while scrolled out of its box's view, hidden or seen through to nothing, and go on once back" in {
      val view = box(20, 20, 100, 100)
      view.setClip(100, 100)
      page.append(view)
      val n = picture(address(gif(40, Seq(0, 1, 2))), 10, 10, in = Some(view))
      def rests(): Unit = {
        reaches("at rest") { film(n).exists(_.state == "resting") }
        still(n)
      }
      def plays(): Unit = {
        reaches("playing") { film(n).exists(_.state == "playing") }
        frames(2)
      }
      try {
        n.setImagePlaying(true)
        plays()
        n.setY(400.0)
        rests()
        n.setY(10.0)
        plays()
        view.setVisible(false)
        rests()
        view.setVisible(true)
        plays()
        view.setOpacity(0.0)
        rests()
        view.setOpacity(1.0)
        plays()
      } finally {
        n.dispose()
        view.dispose()
      }
    }

    "rest while the window is hidden" in {
      val n = picture(address(gif(40, Seq(0, 1, 2))), 20, 20)
      try {
        n.setImagePlaying(true)
        frames(2)
        Abi.eui_window(0L, 0, 0, 0)
        reaches("at rest") { film(n).exists(_.state == "resting") }
        still(n)
        Abi.eui_window(0L, 0, 0, 1)
        frames(2)
      } finally n.dispose()
    }
  }

  "Moving pictures among words" should {
    // words with `pictures` among them, at 20, 20, drawn `size` tall
    def words(pictures: List[String], size: Double = 32.0): RenderNode = {
      val n = Nodes.richText()
      n.setFontSize(size)
      n.setColor("#ffffff")
      n.setX(20)
      n.setY(20)
      n.setRuns(pictures.map(p => TextRun(":p:", image = p)) :+ TextRun(" and so on"), _ => ())
      page.append(n)
      n
    }
    def states: List[String] =
      "(?m) (playing|resting|ended)$".r.findAllMatchIn(Abi.eui_image_moving()).map(_.group(1)).toList
    def laid: Int = "laid (\\d+)".r.findFirstMatchIn(Abi.eui_text_report()).get.group(1).toInt
    // the middle of the first picture of `n`, in the window
    def middle(n: RenderNode): (Double, Double) = {
      val b = n.wordBoxes(0, 1).head
      (20 + b.x + b.width / 2, 20 + b.y + b.height / 2)
    }

    "play where the words have them, the words not laid out again for a frame" in {
      // (small enough that all ten are on the page: one out of sight does not play)
      val n = words(List.fill(10)(address(gif(20, Seq(0, 1, 2)))), 20.0)
      try {
        n.setRunsPlaying(true)
        reaches("ten play") { states == List.fill(10)("playing") }
        frames(20)
        val was = laid
        frames(60)
        laid shouldBe was
        n.setRunsPlaying(false)
        reaches("at rest") { states == List.fill(10)("resting") }
        still(n)
      } finally n.dispose()
      states shouldBe Nil
    }

    "be their first frame, and nothing kept to play them, where the words are never told to" in {
      val n = words(List(address(gif(20, Seq(0, 1, 2)))))
      try {
        val (x, y) = middle(n)
        shows(x, y, colours(0))
        still(n)
        states shouldBe Nil
      } finally n.dispose()
    }

    "go on as the words are given again, and go with the words that had them" in {
      val moving = address(gif(20, Seq(0, 1, 2)))
      val n = words(List(moving))
      try {
        n.setRunsPlaying(true)
        frames(4)
        def one: String = Abi.eui_image_moving().linesIterator.drop(1).next().takeWhile(_ != ' ')
        val was = one
        n.setRuns(List(TextRun("Before "), TextRun(":p:", image = moving), TextRun(" after")), _ => ())
        frames(4)
        one shouldBe was
        // (where it is now)
        val b = n.wordBoxes(7, 8).head
        n.setRunsPlaying(false)
        reaches("at rest") { states == List("resting") }
        val at = " frame (\\d+) ".r.findFirstMatchIn(Abi.eui_image_moving()).get.group(1).toInt
        shows(20 + b.x + b.width / 2, 20 + b.y + b.height / 2, colours(at))
        n.setRuns(List(TextRun("None")), _ => ())
        reaches("none") { states == Nil }
      } finally n.dispose()
    }
  }

  "Thirty of them" should {
    "all play, each holding a few frames of its own size and no more" in {
      val bytes = address(gif(120, Seq(0, 1, 2)))
      val all = (0 until 30).toList.map(i => picture(bytes, 10 + (i % 10) * 38, 10 + (i / 10) * 38, 32.0))
      try {
        all.foreach(_.setImagePlaying(true))
        all.foreach(n => reaches("round once") { film(n).exists(_.turn >= 1) })
        val scale = sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0)
        val held = "holding (\\d+) KB".r.findFirstMatchIn(Abi.eui_image_moving()).get.group(1).toDouble
        // two frames as they are drawn, and the canvas each is read on
        held should be <= 30 * (2 * math.pow(32 * scale + 1, 2) + 120.0 * 120.0) * 4 / 1024 + 1
      } finally all.foreach(_.dispose())
    }
  }
}
