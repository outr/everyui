package everyui.qt

import everyui.Color
import everyui.component.TextView
import everyui.component.types.FontWeight
import everyui.render.{Nodes, Platform}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A weight a family has no face of drawn in the face a browser chooses (CSS Fonts 4's matching): above 500 the next
  * heavier, then lighter; 400 to 500 up to 500, then lighter, then heavier; below 400 lighter, then heavier. Qt takes
  * the nearest, so a semibold 600 of the system's face where it has no SemiBold (Noto Sans: Medium and Bold) was drawn
  * Medium, lighter than the browser's Bold: Voidcraft's badge count "3" looked thin. */
class QtFontWeightSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // the window's pixels, ARGB, and its width
  private def window(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-weight", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }

  "A weight a family has no face of" should {
    "be drawn as a browser chooses among Regular and Bold" in {
      List(600, 700, 800, 900).map(Abi.eui_test_css_weight("400,700", _)) shouldBe List(700, 700, 700, 700)
      List(100, 300, 400, 450, 500).map(Abi.eui_test_css_weight("400,700", _)) shouldBe List(400, 400, 400, 400, 400)
    }

    "be drawn as a browser chooses among many weights" in {
      val noto = "100,300,400,500,700,900"
      List(600, 800, 450, 350, 250, 200).map(Abi.eui_test_css_weight(noto, _)) shouldBe List(700, 900, 500, 300, 100, 100)
      // 400 to 500 goes up only as far as 500, then lighter
      Abi.eui_test_css_weight("300,600", 450) shouldBe 300
      Abi.eui_test_css_weight("600,700", 450) shouldBe 600
      // above 500 lighter only where nothing is heavier
      Abi.eui_test_css_weight("100,400,500", 600) shouldBe 500
    }

    "be drawn in the system's face as a browser chooses: a semibold 600 with no SemiBold in its Bold" in {
      val drawn = Abi.eui_test_font_weight("", 600, 0)
      // its own SemiBold where it has one; else the next heavier, its Bold where it has one (as here, Noto Sans)
      drawn should be >= 600
      if (drawn != 600) drawn shouldBe Abi.eui_test_font_weight("", 700, 0)
      // and so drawn, the same pixels as a bold 700's, with the app drawn larger too
      for (zoom <- List(1.0, 1.25, 1.75, 2.0)) withClue("the app drawn " + zoom + " times its size: ") { semibold(drawn, zoom) }
    }
  }

  private def semibold(drawn: Int, zoom: Double): Unit = {
    Abi.eui_window(0L, 400, 200, 1)
    Platform.setUiScale(zoom)
    val page = Nodes.container()
    page.setWidth(400.0)
    page.setHeight(200.0)
    page.setBackgroundColor("#ffffff")
    val counts = List(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).zipWithIndex.map { (w, i) =>
      val count = TextView("3", 20.0, Color.Black)
      count.font.weight @= w
      // 64 apart: the same fraction of the screen's pixel at every zoom and QT_SCALE_FACTOR, so the same pixels
      count.position.left @= 20.0 + i * 64.0
      count.position.top @= 20.0
      page.append(count.node)
      count
    }
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(50.0)
    val (pixels, width) = window()
    val scale = zoom * width / 400.0
    def crop(i: Int): Vector[Int] = (for {
      y <- (20.0 * scale).toInt until (60.0 * scale).toInt
      x <- ((20.0 + i * 64.0) * scale).toInt until ((70.0 + i * 64.0) * scale).toInt
    } yield pixels(y * width + x) & 0xffffff).toVector
    // the ink of each: dark pixels
    def ink(i: Int): Int = crop(i).count(p => (p & 0xff) < 128)
    page.dispose()
    counts.foreach(_.dispose())
    Platform.setUiScale(1.0)
    Abi.eui_window(0L, 800, 600, 1)
    if (drawn != 600) {
      withClue("SemiBold drawn as Bold: ") { crop(1) shouldBe crop(2) }
      withClue("heavier than Medium: ") { ink(1) should be > ink(0) }
    }
  }
}
