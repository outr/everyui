package everyui.qt

import everyui.component.ImageView
import everyui.image.Image
import everyui.render.Nodes
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An SVG picture fills the box the app gives it, as in a browser, whatever its lengths are in: QtSvg reads a length in
  * percent as that many pixels, so Voidcraft's checkerboard (a pattern over a `<rect width="100%" height="100%">`, from
  * a `data:` address, `sizedByPicture` false) drew as a 100-pixel square in its box's corner (desktop audit, `f8.png`).
  * The layer writes each percent length as the user units it is before QtSvg reads the document (`svgSized`): from a
  * `data:` address and from a file, under either renderer, at every scale (qt/scaledTest and qt/quickTest run it). */
class QtSvgPictureSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val white = 0xffffff
  private val shade = 0xe3e3e3

  /** Voidcraft's checkerboard, `w` by `h`: its SVG as it makes it. */
  private def checkerboard(w: Int, h: Int): String =
    s"""<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h"><defs><pattern id="c" width="16" height="16" patternUnits="userSpaceOnUse">""" +
      """<rect width="16" height="16" fill="#ffffff"/><rect width="8" height="8" fill="#e3e3e3"/><rect x="8" y="8" width="8" height="8" fill="#e3e3e3"/>""" +
      """</pattern></defs><rect width="100%" height="100%" fill="url(#c)"/></svg>"""

  private def dataAddress(svg: String): String =
    "data:image/svg+xml;base64," + java.util.Base64.getEncoder.encodeToString(svg.getBytes("UTF-8"))

  // the window's pixels (RGB), its width, and the screen's pixels to one of the window's
  private def window(): (Array[Int], Int, Double) = {
    val file = java.io.File.createTempFile("everyui-svg", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size).map(_ & 0xffffff), size(0), size(0) / 400.0)
    } finally file.delete()
  }

  /** `source` shown by a view `w` by `h` at (20, 20) of a black window 400 by 300, sized by the app; the window's pixels. */
  private def shown(source: String, natural: (Double, Double), w: Double, h: Double): (Array[Int], Int, Double) = {
    Abi.eui_window(0L, 400, 300, 1)
    val page = Nodes.container()
    page.setWidth(400.0)
    page.setHeight(300.0)
    page.setBackgroundColor("#000000")
    val view = new ImageView
    view.sizedByPicture @= false
    view.size.width @= w
    view.size.height @= h
    view.position.left @= 20.0
    view.position.top @= 20.0
    view.image @= new Image(source, natural._1, natural._2)
    page.append(view.node)
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(150.0)
    try window()
    finally {
      view.dispose()
      page.dispose()
      Abi.eui_window(0L, 800, 600, 1)
    }
  }

  private def at(p: (Array[Int], Int, Double), x: Double, y: Double): Int =
    p._1((y * p._3).toInt * p._2 + (x * p._3).toInt)

  private def board(p: (Array[Int], Int, Double), x: Double, y: Double): Unit =
    withClue(f"at ($x%.0f, $y%.0f): #${at(p, x, y)}%06x ") { Set(white, shade) should contain (at(p, x, y)) }

  "An SVG picture whose lengths are in percent" should {
    "fill its box from a data address, not a 100-pixel square in its corner" in {
      val p = shown(dataAddress(checkerboard(240, 160)), (240.0, 160.0), 240.0, 160.0)
      // inside the old square, past it across and down, and at the far corner
      for ((x, y) <- List((30.0, 30.0), (200.0, 40.0), (40.0, 150.0), (255.0, 175.0))) board(p, x + 0.5, y + 0.5)
      // and nothing past the box
      at(p, 270.0, 100.0) shouldBe 0
      at(p, 100.0, 190.0) shouldBe 0
    }
    "fill a box of another size than its own, drawn from its vectors" in {
      val p = shown(dataAddress(checkerboard(120, 80)), (120.0, 80.0), 360.0, 240.0)
      for ((x, y) <- List((25.0, 25.0), (300.0, 100.0), (120.0, 250.0), (375.0, 255.0))) board(p, x + 0.5, y + 0.5)
    }
    "fill its box from a file the same" in {
      val file = java.io.File.createTempFile("everyui-checkerboard", ".svg")
      try {
        java.nio.file.Files.write(file.toPath, checkerboard(240, 160).getBytes("UTF-8"))
        val p = shown(file.toURI.toString, (240.0, 160.0), 240.0, 160.0)
        for ((x, y) <- List((200.0, 40.0), (40.0, 150.0), (255.0, 175.0))) board(p, x + 0.5, y + 0.5)
      } finally file.delete()
    }
    "take its natural size from its viewBox where its width and height are in percent, and place what is in it by it" in {
      val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="100%" height="100%" viewBox="0 0 40 20">""" +
        """<rect width="100%" height="100%" fill="#ff0000"/><circle cx="50%" cy="50%" r="5" fill="#0000ff"/></svg>"""
      val source = dataAddress(svg)
      var natural = (-1.0, -1.0)
      everyui.render.Platform.loadImage(source, (w, h) => natural = (w, h))
      Abi.eui_test_pump(50.0)
      natural shouldBe (40.0, 20.0)
      val p = shown(source, natural, 200.0, 100.0)
      // red to the box's far corner, the circle at its middle (120, 70), 25 across
      at(p, 215.5, 115.5) shouldBe 0xff0000
      at(p, 120.5, 70.5) shouldBe 0x0000ff
      at(p, 120.5 + 35, 70.5) shouldBe 0xff0000
    }
  }
}
