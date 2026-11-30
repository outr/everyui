package everyui.qt

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.component.types.FontWeight
import everyui.font.Faces
import everyui.render.{Nodes, Platform}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A count in a small pill, its words centred in it as an app centres them (`(pill - words) / 2`), drawn where a
  * browser draws it: its baseline where Chrome puts it in the shared line (the face's ascent and descent each rounded
  * to whole pixels, the leading split about them with the part above rounded down), at 9 to 12 px, semibold, the app
  * drawn 1, 1.25, 1.75 and 2 times its size. The baseline is read off the window's pixels, as the row under the lowest
  * row the digits ("12", both flat on it) ink more than half: Qt put it at the face's own baseline unrounded and drew a
  * count a pixel below the browser's at 9 and 12 px, which in a 15 px pill is a pixel off its middle. */
class QtTextCentreSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val fonts = List(9.0, 10.0, 11.0, 12.0)

  // the window's pixels, ARGB, and its width
  private def window(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-centre", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }

  /** Where a browser puts the baseline of `size` px Open Sans in its line, from the line's top, on a screen of `ratio`
    * pixels to the app's (whole screen pixels: `Face.webBaseline`). */
  private def browserBaseline(size: Double, ratio: Double): Double = Faces("Open Sans", 600).webBaseline(size, ratio)

  // each pill drawn at `zoom`: where its digits' baseline is, against where a browser has it, both in the window's pixels
  private def drawn(zoom: Double): List[(Double, Double, Double)] = {
    Abi.eui_window(800, 600, 1)
    Platform.setUiScale(zoom)
    val page = Nodes.container()
    page.setWidth(800.0)
    page.setHeight(600.0)
    page.setBackgroundColor("#ffffff")
    val pills = fonts.zipWithIndex.map { (size, i) =>
      val label = TextView("12", size, Color.Black)
      label.font.family @= "Open Sans"
      label.font.weight @= FontWeight.SemiBold
      // as tall as the words' line and 8 more, so its words' top is on a whole pixel at every zoom here
      val tall = Faces("Open Sans", 600).lineHeight(size) + 8.0
      val pill = new Container
      pill.size.height @= tall
      pill.size.width := math.max(tall, label.size.width() + 8.0)
      pill.radius @= tall / 2.0
      pill.backgroundColor @= Color.fromHex("#1e88e5")
      pill.children += label
      label.position.left := (pill.size.width() - label.size.width()) / 2.0
      label.position.top := (tall - label.size.height()) / 2.0
      pill.position.left @= 20.0 + i * 40.0
      pill.position.top @= 20.0
      page.append(pill.node)
      (size, pill, tall)
    }
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(50.0)
    val (pixels, width) = window()
    // the screen's pixels to each of the window's (QT_SCALE_FACTOR), and to each of the app's
    val ratio = width / 800.0
    val scale = zoom * ratio
    val found = pills.map { (size, pill, tall) =>
      val x0 = math.floor((20.0 + fonts.indexOf(size) * 40.0) * scale).toInt
      val x1 = math.ceil((20.0 + fonts.indexOf(size) * 40.0 + pill.size.width()) * scale).toInt
      // rows whose darkest pixel is more ink than the pill's blue: the digits' (the page round it is white)
      val inked = (math.floor(20.0 * scale).toInt until math.ceil((20.0 + tall) * scale).toInt).filter { y =>
        (x0 until x1).exists { x =>
          val p = pixels(y * width + x)
          ((p >> 16) & 0xff) < 100 && (p & 0xff) < 115
        }
      }
      val top = 20.0 + (tall - Faces("Open Sans", 600).lineHeight(size)) / 2.0
      (size, inked.lastOption.map(_ + 1.0).getOrElse(-1.0), (top + browserBaseline(size, ratio)) * scale)
    }
    page.dispose()
    pills.foreach(_._2.dispose())
    Platform.setUiScale(1.0)
    found
  }

  // what is drawn off the browser's baseline by half a pixel or more
  private def wrong(zoom: Double): List[String] = drawn(zoom).collect {
    case (size, at, browser) if math.abs(at - browser) >= 0.5 =>
      size.toInt.toString + " px at " + zoom + ": baseline at " + at + ", the browser's at " + browser
  }

  "A count in a small pill" should {
    "sit on the browser's baseline, centred in its pill as on the web" in {
      wrong(1.0) shouldBe Nil
    }

    "sit so with the app drawn 1.25 times its size" in {
      wrong(1.25) shouldBe Nil
    }

    "sit so with the app drawn 1.75 times its size" in {
      wrong(1.75) shouldBe Nil
    }

    "sit so with the app drawn twice its size" in {
      wrong(2.0) shouldBe Nil
    }
  }
}
