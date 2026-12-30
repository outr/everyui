package everyui.qt

import everyui.component.ImageView
import everyui.image.Image
import everyui.render.Nodes
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.file.Files

/** A raster picture in a box larger than itself, under either renderer: its pixels smoothed into each other, or each a
  * sharp square (`ImageView.smooth`); and a large one drawn from its own pixels, never from a copy scaled up to the
  * screen's (a photo of 4700 a side on a screen of twice the pixels held 350 MB for its 88). */
class QtPictureStretchSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val red = 0xff0000
  private val blue = 0x0000ff

  /** A BMP of `side` pixels square, red and blue by turns in squares of `cell`, in a file of its own. */
  private def board(side: Int, cell: Int): java.io.File = {
    val row = (side * 3 + 3) / 4 * 4
    val out = java.nio.ByteBuffer.allocate(54 + row * side).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    out.put('B'.toByte).put('M'.toByte).putInt(54 + row * side).putInt(0).putInt(54)
    out.putInt(40).putInt(side).putInt(-side).putShort(1).putShort(24)   // (its rows from the top down)
    for (y <- 0 until side; x <- 0 until side) {
      val c = if ((x / cell + y / cell) % 2 == 0) red else blue
      out.position(54 + y * row + x * 3)
      out.put(c.toByte).put((c >> 8).toByte).put((c >> 16).toByte)
    }
    val file = java.io.File.createTempFile("everyui-board", ".bmp")
    Files.write(file.toPath, out.array)
    file
  }

  /** `file`, `side` pixels square, in a box of `box` at the corner of a window 400 square: what `read` makes of the view and
    * the window's pixels (at one of the window's own, by its scale). */
  private def shown[T](file: java.io.File, side: Int, box: Double)(read: (ImageView, () => (Double, Double) => Int) => T): T = {
    Abi.eui_window(0L, 400, 400, 1)
    val page = Nodes.container()
    page.setWidth(400.0)
    page.setHeight(400.0)
    page.setBackgroundColor("#000000")
    val view = new ImageView
    view.sizedByPicture @= false
    view.size.width @= box
    view.size.height @= box
    view.image @= new Image(file.toURI.toString, side.toDouble, side.toDouble)
    page.append(view.node)
    QtLayerSpec.rootNode.append(page)
    def pixels(): (Double, Double) => Int = {
      Abi.eui_test_pump(150.0)
      val shot = java.io.File.createTempFile("everyui-board", ".png")
      try {
        Abi.eui_screenshot(shot.getAbsolutePath) shouldBe 0
        val size = new Array[Int](2)
        val all = Abi.eui_decode(Files.readAllBytes(shot.toPath), size)
        val ratio = size(0) / 400.0
        (x, y) => all((y * ratio).toInt * size(0) + (x * ratio).toInt) & 0xffffff
      } finally shot.delete()
    }
    try read(view, () => pixels())
    finally {
      view.dispose()
      page.dispose()
      Abi.eui_window(0L, 800, 600, 1)
      file.delete()
    }
  }

  "A picture larger than itself" should {
    "be smoothed, and each of its pixels a square where the app says so, and smoothed again" in {
      shown(board(4, 1), 4, 200.0) { (view, pixels) =>
        // across its first row, 50 of the window's pixels to each of its own
        def row(): Set[Int] = {
          val at = pixels()
          (1 until 199).map(x => at(x.toDouble, 25.0)).toSet
        }
        row().size should be > 8
        view.smooth @= false
        row() shouldBe Set(red, blue)
        val at = pixels()
        at(48.0, 25.0) shouldBe red
        at(52.0, 25.0) shouldBe blue
        at(52.0, 52.0) shouldBe red
        view.smooth @= true
        row().size should be > 8
      }
    }
    "be smoothed in a box smaller than itself, whatever the app says" in {
      shown(board(200, 1), 200, 100.0) { (view, pixels) =>
        view.smooth @= false
        // (by turns a pixel, two to one of the window's: a mix of both, or, where the screen has as many, each its own)
        val at = pixels()
        val seen = (10 until 90).map(x => at(x.toDouble, 50.0)).toSet
        if (sys.env.get("QT_SCALE_FACTOR").flatMap(_.toDoubleOption).getOrElse(1.0) == 1.0)
          seen.intersect(Set(red, blue)) shouldBe Set.empty
      }
    }
    "be drawn from its own pixels where it is large, none scaled up beforehand" in {
      Abi.eui_audit(1)
      try shown(board(1200, 300), 1200, 3600.0) { (_, pixels) =>
        val at = pixels()
        // (squares of 900: the window shows the first alone)
        at(200.0, 200.0) shouldBe red
        val line = Abi.eui_audit_report().split('\n').head
        withClue(line) {
          if (QtOnDisplay.renderer != "raster") {
            val held = "holding [0-9]+ textures of ([0-9]+) KB".r.findFirstMatchIn(line).map(_.group(1).toDouble).get
            held should (be >= 1200.0 * 1200 * 4 / 1024 and be < 1200.0 * 1200 * 4 / 1024 * 1.5)
          }
        }
      } finally Abi.eui_audit(0)
    }
  }
}
