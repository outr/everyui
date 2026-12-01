package everyui.qt

import everyui.Color
import everyui.component.TextView
import everyui.render.{Nodes, Platform}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** Words drawn larger with the app are as much larger as it is, measured and drawn: Qt takes a size in points to the
  * whole pixels nearest it, so a 10 px label with the app drawn 1.25 times larger was laid out and drawn at 13 px, not
  * 12.5, 4 % wider than the web's (and the same at 1.75: 17.5 to 18). Each label's width as the layer measures it, and
  * the width of its ink in the window's pixels, against the same label at the app's own size, at 9 to 12 px and 10.5,
  * with the app drawn 1.25, 1.75 and 2 times its size. */
class QtFontSizeSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val sizes = List(9.0, 10.0, 10.5, 11.0, 12.0)
  private val words = "Hamburgefonstiv 1234"

  // the window's pixels, ARGB, and its width
  private def window(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-size", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }

  // the screen's pixels to each of the window's (QT_SCALE_FACTOR)
  private var ratio = 1.0

  // each label drawn at `zoom`: its measured width and the width of its ink, both in the app's pixels
  private def drawn(zoom: Double): List[(Double, Double)] = {
    Abi.eui_window(0L, 800, 600, 1)
    Platform.setUiScale(zoom)
    val page = Nodes.container()
    page.setWidth(800.0)
    page.setHeight(600.0)
    page.setBackgroundColor("#ffffff")
    val labels = sizes.zipWithIndex.map { (size, i) =>
      val label = TextView(words, size, Color.Black)
      label.font.family @= "Open Sans"
      label.position.left @= 16.0
      label.position.top @= 16.0 + i * 32.0
      page.append(label.node)
      label
    }
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(50.0)
    val (pixels, width) = window()
    ratio = width / 800.0
    val scale = zoom * ratio
    val found = labels.zipWithIndex.map { (label, i) =>
      val rows = math.floor((16.0 + i * 32.0) * scale).toInt until math.ceil((16.0 + i * 32.0 + 24.0) * scale).toInt
      // how much of each column is ink, as its darkest pixel is dark: the ink's edges to a fraction of a pixel, the
      // first column's ink at its right and the last's at its left (H's stem, 4's bar)
      val ink = (0 until width).map(x => rows.map(y => 1.0 - (pixels(y * width + x) & 0xff) / 255.0).max)
      val inked = ink.indices.filter(ink(_) > 0.02)
      val across = if (inked.isEmpty) 0.0 else inked.last + ink(inked.last) - (inked.head + 1 - ink(inked.head))
      (label.size.width(), across / scale)
    }
    page.dispose()
    labels.foreach(_.dispose())
    Platform.setUiScale(1.0)
    found
  }

  private lazy val own = drawn(1.0)

  // what is a different size from the app's own by more than 0.3 % measured, or by a pixel of the screen's in its ink at
  // the app's own size (Qt places a letter at a quarter of a pixel, so the first and last are up to a pixel apart
  // between sizes): 12.5 px drawn at 13 was 1.5 to 4 of them wider
  private def wrong(zoom: Double): List[String] = drawn(zoom).zip(own).zip(sizes).collect {
    case (((measured, ink), (measured1, ink1)), size)
        if math.abs(measured / measured1 - 1.0) > 0.003 || math.abs(ink - ink1) > 1.0 / ratio =>
      s"$size px at $zoom: measured $measured (${measured1} at 1), ink $ink ($ink1 at 1)"
  }

  "Words with the app drawn larger" should {
    "be as wide as at its own size, 1.25 times larger" in {
      wrong(1.25) shouldBe Nil
    }
    "and 1.75 times larger" in {
      wrong(1.75) shouldBe Nil
    }
    "and twice" in {
      wrong(2.0) shouldBe Nil
    }
  }
}
