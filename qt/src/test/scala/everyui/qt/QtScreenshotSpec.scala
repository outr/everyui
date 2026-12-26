package everyui.qt

import everyui.capture.SnapshotImage
import everyui.render.{Nodes, Platform, RenderNode, SnapshotAccess}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The app's window taken as a picture (`Platform.screenshot`, `Snapshot.window`), under whichever renderer draws the
  * run: the window's size, what it shows where it shows it, and a secure field's dots whatever it holds. On both
  * editions. */
class QtScreenshotSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def window(scale: Double): SnapshotImage = {
    var shot: Option[SnapshotImage] = None
    SnapshotAccess.window(scale, s => shot = s)
    shot.get
  }

  private def box(x: Double, y: Double, width: Double, height: Double, colour: String): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(width)
    n.setHeight(height)
    n.setBackgroundColor(colour)
    n
  }

  /** `f` with a white page over the window, 800 by 600, a red box in it at 100, 50 (200 by 100), and `more` on it. */
  private def shown[T](more: List[RenderNode] = Nil)(f: => T): T = {
    Abi.eui_window(0L, 800, 600, 1)
    val page = box(0.0, 0.0, 800.0, 600.0, "#ffffff")
    val red = box(100.0, 50.0, 200.0, 100.0, "#ff0000")
    page.append(red)
    more.foreach(page.append)
    QtLayerSpec.rootNode.append(page)
    try {
      Abi.eui_test_pump(120.0)
      f
    }
    finally {
      page.dispose()
      (red :: more).foreach(_.dispose())
    }
  }

  "The window's picture" should {
    "be as large as the window, times the scale, and show what it shows where it shows it" in {
      Platform.screenshots shouldBe true
      shown() {
        for (scale <- List(1.0, 0.5, 2.0)) {
          val shot = window(scale)
          (shot.width, shot.height) shouldBe ((800 * scale).toInt, (600 * scale).toInt)
          def at(x: Double, y: Double): Int = QtLayerSpec.pixel(shot.png, (x * scale).toInt, (y * scale).toInt) & 0xffffff
          at(200.0, 100.0) shouldBe 0xff0000
          at(50.0, 100.0) shouldBe 0xffffff
          at(200.0, 200.0) shouldBe 0xffffff
        }
      }
    }

    "answer Platform.screenshot at once, in base64, no more than 1920 across" in {
      shown() {
        val png = java.util.Base64.getDecoder.decode(Platform.screenshot())
        val size = new Array[Int](2)
        Abi.eui_decode(png, size)
        size(0) should (be >= 800 and be <= 1920)
        size(0).toDouble / size(1) shouldBe (800.0 / 600.0) +- 0.01
      }
    }

    "show a secure field's dots, whatever it holds" in {
      def shot(secure: Boolean, words: String): List[Byte] = {
        val field = Nodes.input(secure)
        field.setX(100.0)
        field.setY(300.0)
        field.setWidth(300.0)
        field.setHeight(30.0)
        field.setValue(words)
        shown(List(field))(window(1.0).png.toList)
      }
      shot(secure = true, "aaaaaaaa") shouldBe shot(secure = true, "WWWWWWWW")
      shot(secure = false, "aaaaaaaa") should not be shot(secure = false, "WWWWWWWW")
    }
  }
}
