package everyui.qt

import everyui.Color
import everyui.component.{Component, Container, RichText, TextView}
import everyui.markdown.{ListView, MarkdownView}
import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A message streamed into a transcript's bubble on Qt, as Voidcraft saw it under raster (the JVM edition, Plasma on
  * Wayland, 2026-12-16): a paragraph ending "The plan is already set:", then a Markdown list appended a few letters at
  * a time, each item starting in bold and one with a code span, then the whole settled. The paragraph drew, but the
  * list kept its room in the grown bubble and drew nothing there until a selection drew its words again. Here the
  * message is a `MarkdownView` measuring its lines (as a chat's) in a rounded bubble that cuts what it holds, sized to
  * it as it grows, in a column of its own; plain, and with a glyph turning in the bubble (a streaming message's
  * spinner, which has the bubble drawn through its effect); at the app's size and larger. After the list has streamed
  * in, and again once it settles, with no other change and no input, what the window's store holds (what was put on
  * the screen) is what a whole repaint draws, and the list's rows hold their words there. */
class QtStreamedListSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val paragraph = "Each of the three agents takes a part of the work, and none of them waits on another " +
    "before it starts. The plan is already set:"
  private val list = "\n\n- **Writer:** reads the plan and writes the first pass of the code, file by file, " +
    "with its tests.\n- **Reviewer:** reviews each change as it lands and says what it would do differently.\n" +
    "- **Runner:** runs `agy usage` after every step and keeps the budget in view."
  private val ground = "#0b1020"
  private val bubbleColour = "#22304a"
  private val spin = "rotation 1 0 0:0:0 1:6.283:0"

  // a picture of the window, its pixels ARGB and its width
  private def picture(take: String => Int): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-streamed-list", ".png")
    try {
      take(file.getAbsolutePath) shouldBe 0
      val size = new Array[Int](2)
      (Abi.eui_decode(java.nio.file.Files.readAllBytes(file.toPath), size), size(0))
    } finally file.delete()
  }
  // two pixels apart by more than rounding: a channel more than 2 off
  private def differs(a: Int, b: Int): Boolean =
    (0 until 32 by 8).exists(s => math.abs(((a >> s) & 0xff) - ((b >> s) & 0xff)) > 2)
  // the window's pixels as its store holds them (what was put on the screen), and as a whole repaint draws them: how
  // many differ by more than rounding, and the store's picture
  private def apart(): (Int, Array[Int], Int) = {
    val (shown, width) = picture(Abi.eui_test_screen)
    val (whole, _) = picture(Abi.eui_screenshot)
    shown.length shouldBe whole.length
    (shown.indices.count(i => differs(shown(i), whole(i))), shown, width)
  }
  // the pixels in `c`'s box, in the store's picture `px` (`width` across: the window's 600 at the screen's pixels and the
  // app's zoom), that are not the bubble's colour: its words
  private def ink(c: Component, px: Array[Int], width: Int, zoom: Double): Int = {
    val s = width / 600.0 * zoom
    val colour = Color.fromHex(bubbleColour)
    val bg = (Color.channel(colour.red) << 16) | (Color.channel(colour.green) << 8) | Color.channel(colour.blue)
    def at(v: Double): Int = math.floor(v * s).toInt
    val xs = at(c.absoluteLeft) until math.min(width, at(c.absoluteLeft + c.size.width()))
    val ys = at(c.absoluteTop) until math.min(px.length / width, at(c.absoluteTop + c.size.height()))
    xs.flatMap(x => ys.map(y => px(y * width + x))).count(p => differs(p | 0xff000000, bg | 0xff000000))
  }

  // the lists under `c`
  private def lists(c: Component): Vector[ListView] = c match {
    case l: ListView => Vector(l)
    case k: Container => k.children().flatMap(lists)
    case _ => Vector.empty
  }
  // the lines of words shown under `c` (not the probes a paragraph measures in, out of sight), each with words
  private def lines(c: Component): Vector[Component] =
    if (!c.visible()) Vector.empty
    else c match {
      case r: RichText => if (r.runs().exists(_.text.trim.nonEmpty)) Vector(r) else Vector.empty
      case k: Container => k.children().flatMap(lines)
      case _ => Vector.empty
    }

  // the content streamed in, a piece of `size` letters at a time, a frame or two after each
  private def stream(md: MarkdownView, from: String, text: String, size: Int): Unit = {
    var at = 0
    while (at < text.length) {
      val next = math.min(text.length, at + size)
      md.content @= from + text.substring(0, next)
      Abi.eui_test_pump(20.0)
      at = next
    }
  }

  private def streamed(spinning: Boolean, zoom: Double): Unit = {
    Abi.eui_window(0L, 600, 700, 1)
    Platform.setUiScale(zoom)
    val page = new Container {
      size.width @= 600.0 / zoom
      size.height @= 700.0 / zoom
      backgroundColor @= Color.fromHex(ground)
    }
    val column = new Container {
      position.left @= 12.0
      position.top @= 12.0
      size.width @= 576.0 / zoom - 12.0
      size.height @= 676.0 / zoom - 12.0
    }
    val md = new MarkdownView(measures = true, breaks = true)
    md.position.left @= 12.0
    md.position.top @= 8.0
    md.size.width @= math.min(440.0, 576.0 / zoom - 48.0)
    val bubble = new Container {
      position.left @= 8.0
      position.top @= 8.0
      size.width := md.size.width() + 24.0
      size.height := md.size.height() + 16.0
      radius @= 12.0
      backgroundColor @= Color.fromHex(bubbleColour)
      children += md
    }
    val glyph = new TextView {
      content @= "C"
      position.left @= 4.0
      position.top @= 4.0
    }
    if (spinning) bubble.children += glyph
    column.children += bubble
    page.children += column
    QtLayerSpec.rootNode.append(page.node)
    try {
      if (spinning) Abi.eui_motion(glyph.node.sg, spin)
      Abi.eui_test_pump(50.0)
      stream(md, "", paragraph, 12)
      stream(md, paragraph, list, 7)
      // (as the window draws it with nothing else asked of it: the frames streaming asked, then the clock left alone)
      Abi.eui_test_pump(200.0)
      val rows = md.children().flatMap(lists).flatMap(lines).toList
      val (streamedApart, px, width) = apart()
      withClue(s"after the list streamed in (spinning $spinning, at $zoom): ") {
        md.children().size shouldBe 2
        streamedApart shouldBe 0
        // three items, a line or two each
        rows.size should be >= 3
        rows.foreach(r => withClue(r.kind + " at " + r.absoluteTop + ": ") { ink(r, px, width, zoom) should be > 0 })
      }
      // the last delta: the same words settled
      md.content @= (paragraph + list).trim
      Abi.eui_test_pump(200.0)
      val (settledApart, after, _) = apart()
      withClue(s"once settled (spinning $spinning, at $zoom): ") {
        settledApart shouldBe 0
        rows.foreach(r => withClue(r.kind + " at " + r.absoluteTop + ": ") { ink(r, after, width, zoom) should be > 0 })
      }
    } finally {
      if (spinning) Abi.eui_motion(glyph.node.sg, "")
      page.node.remove()
      page.dispose()
      Platform.setUiScale(1.0)
      Abi.eui_window(0L, 800, 600, 1)
    }
  }

  "A Markdown list streamed into a bubble after its paragraph" should {
    "be drawn as it comes in, with nothing else drawing it again" in streamed(spinning = false, zoom = 1.0)
    "be drawn as it comes in where a glyph turning in the bubble has it drawn through its effect" in
      streamed(spinning = true, zoom = 1.0)
    "be drawn as it comes in with the app drawn larger" in streamed(spinning = false, zoom = 1.25)
  }
}
