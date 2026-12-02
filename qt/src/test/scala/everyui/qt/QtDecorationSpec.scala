package everyui.qt

import everyui.render.{Nodes, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A child's shadow and focus ring, which the box it is in draws, as a browser stacks them: over that box's own fill
  * and border, under the child. A card filled grey and bordered holds a blue child with a black shadow below it and a
  * red ring round it; each is read off the window where only it lies, and the child's middle is the child's own. The
  * quick renderer draws it as raster does (QtQuickParitySpec). */
class QtDecorationSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // the window's pixels, ARGB, and its width
  private def window(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-decoration", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }

  private def box(in: RenderNode, x: Double, y: Double, w: Double, h: Double, colour: String): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    n.setBackgroundColor(colour)
    in.append(n)
    n
  }
  private def hex(c: Int): String = "#%06x".format(c & 0xffffff)
  private def channels(c: Int): (Int, Int, Int) = ((c >> 16) & 0xff, (c >> 8) & 0xff, c & 0xff)

  "A child's shadow and focus ring" should {
    "be drawn over the fill and border of the box it is in, and under the child" in {
      Abi.eui_window(0L, 800, 600, 1)
      val page = box(QtLayerSpec.rootNode, 0, 0, 800, 600, "#ffffff")
      // the card 300 by 200 at 100, 100; the child 100 by 60 at 150, 150 in the window
      val card = box(page, 100, 100, 300, 200, "#e0e0e0")
      card.setRadius(8.0)
      card.setBorder(2.0, "#909090")
      val child = box(card, 50, 50, 100, 60, "#3366cc")
      child.setShadow(0, 14, 4, "#000000")
      child.setFocusRing("#ff0000", 0.0, 3.0, 3.0)
      try {
        Abi.eui_test_pump(120.0)
        val (pixels, width) = window()
        val scale = width / 800.0
        def at(x: Double, y: Double): Int = pixels(math.floor(y * scale).toInt * width + math.floor(x * scale).toInt)
        // the ring's stroke 1.5 to 4.5 outside the child's left edge, half way down it
        val ring = at(147.0, 180.0)
        // the shadow's box 14 below the child's (164 to 224), under its middle, past the ring
        val shadow = at(200.0, 219.0)
        // the card's own fill, beside the child, where nothing of the child's lies
        val fill = at(300.0, 180.0)
        val middle = at(200.0, 180.0)
        withClue("the ring " + hex(ring) + ": ") {
          val (r, g, b) = channels(ring)
          (r > 200 && g < 80 && b < 80) shouldBe true
        }
        withClue("the shadow " + hex(shadow) + ": ") { channels(shadow)._1 should be < 0x80 }
        withClue("the card " + hex(fill) + ": ") { channels(fill) shouldBe ((0xe0, 0xe0, 0xe0)) }
        withClue("the child " + hex(middle) + ": ") { channels(middle) shouldBe ((0x33, 0x66, 0xcc)) }
      } finally {
        child.dispose()
        card.dispose()
        page.dispose()
      }
    }
  }
}
