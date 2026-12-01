package everyui.qt

import everyui.Color
import everyui.kit.Ring
import everyui.render.{Nodes, Platform, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import reactify.*

/** A `Ring` as the window draws it: lit clockwise from the top as far as its fraction, at every size an app draws one
  * (a tile's 11 px pie to a 48 px dial), as a pie (its stroke its radius) and as a thin ring, on a page, on a disc that
  * clips, faded, and with the app drawn larger. Each is sampled at the middle of its lit part and of its track, along the
  * stroke, and, lit less than half of the way, down the line between its halves below its middle, where only track is:
  * the half still turning into view must show no sliver there, though the halves meet a fraction of a pixel along.
  * Each case is drawn with the app at its own size and 1.25, 1.75 and 2 times it, and its points are read in the screen's
  * pixels, so it holds where the screen has more of them than the window (QT_SCALE_FACTOR 1.25, 1.75 and 2). */
class QtRingSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val lit = "#ff0000"
  private val track = "#0000ff"

  // the window's pixels, ARGB, and its width
  private def window(): (Array[Int], Int) = {
    val file = java.io.File.createTempFile("everyui-ring", ".png")
    try {
      Abi.eui_screenshot(file.getAbsolutePath) shouldBe 0
      val png = java.nio.file.Files.readAllBytes(file.toPath)
      val size = new Array[Int](2)
      (Abi.eui_decode(png, size), size(0))
    } finally file.delete()
  }

  // whether a pixel is more the lit colour (red) or the track's (blue), smoothed edges and all
  private def red(p: Int): Boolean = ((p >> 16) & 0xff) > (p & 0xff) + 40
  private def blue(p: Int): Boolean = (p & 0xff) > ((p >> 16) & 0xff) + 40

  // every ring drawn in a box that `hold` makes of its own, the app drawn `zoom` times its size: what is drawn wrong
  private def drawn(hold: (RenderNode, Double) => RenderNode, zoom: Double = 1.0, inset: Double = 4.0): List[String] = {
    // wide enough for the rings drawn twice their size
    Abi.eui_window(0L, 1300, 640, 1)
    Platform.setUiScale(zoom)
    val page = Nodes.container()
    page.setWidth(1300.0)
    page.setHeight(640.0)
    page.setBackgroundColor("#ffffff")
    val diameters = List(11.0, 16.0, 24.0, 48.0)
    val fractions = List(0.05, 0.25, 0.5, 0.9)
    // each ring: its centre, its radius along the stroke's middle, and its fraction
    val rings = for {
      (d, row) <- diameters.zipWithIndex
      (pie, side) <- List(true, false).zipWithIndex
      (f, column) <- fractions.zipWithIndex
    } yield {
      val stroke = if (pie) d / 2.0 else math.max(2.0, d / 8.0)
      val ring = new Ring(d, stroke, Val(f), () => Color.fromHex(lit), () => Color.fromHex(track))
      val x = 20.0 + (side * 4 + column) * 80.0
      val y = 20.0 + row * 80.0
      val box = hold(ring.node, d)
      box.setX(x - inset)
      box.setY(y - inset)
      box.setWidth(d + inset * 2.0)
      box.setHeight(d + inset * 2.0)
      ring.position.left @= inset
      ring.position.top @= inset
      page.append(box)
      (d, pie, f, x + d / 2.0, y + d / 2.0, if (pie) d * 0.375 else d / 2.0 - stroke / 2.0, ring, box)
    }
    QtLayerSpec.rootNode.append(page)
    Abi.eui_test_pump(50.0)
    val (pixels, width) = window()
    // the window's pixels to the app's: its zoom, and the screen's own pixels to each of the window's (QT_SCALE_FACTOR)
    val scale = zoom * width / 1300.0
    def pixel(x: Double, y: Double): Int = pixels(math.floor(y * scale).toInt * width + math.floor(x * scale).toInt)
    def at(cx: Double, cy: Double, radius: Double, turn: Double): Int = {
      val a = turn * 2.0 * math.Pi
      pixel(cx + radius * math.sin(a), cy - radius * math.cos(a))
    }
    val wrong = rings.flatMap { case (d, pie, f, cx, cy, radius, _, _) =>
      val what = (if (pie) "pie " else "ring ") + d.toInt + " px at " + f
      // the middle of the lit part, and of the track
      val litAt = at(cx, cy, radius, f / 2.0)
      val trackAt = at(cx, cy, radius, f + (1.0 - f) / 2.0)
      // lit less than half of the way, it is all track below its middle, a pixel either side of the line between halves
      val sliver = if (f >= 0.5) None else (-1 to 1).map(dx => pixel(cx + dx / scale, cy + radius)).find(red)
      List(
        if (red(litAt)) None else Some(what + ": lit part " + (litAt & 0xffffff).toHexString),
        if (blue(trackAt)) None else Some(what + ": track " + (trackAt & 0xffffff).toHexString),
        sliver.map(p => what + ": lit below its middle " + (p & 0xffffff).toHexString)
      ).flatten
    }
    page.dispose()
    rings.foreach { r =>
      r._8.dispose()
      r._7.dispose()
    }
    Platform.setUiScale(1.0)
    Abi.eui_window(0L, 800, 600, 1)
    wrong
  }

  // so drawn with the app at its own size and 1.25, 1.75 and 2 times it: what is drawn wrong, and at what size
  private def everyZoom(hold: (RenderNode, Double) => RenderNode, inset: Double = 4.0): List[String] =
    List(1.0, 1.25, 1.75, 2.0).flatMap(z => drawn(hold, z, inset).map(w => "at " + z + " times, " + w))

  private def plain(ring: RenderNode, d: Double): RenderNode = {
    val box = Nodes.container()
    box.append(ring)
    box
  }

  // as Voidcraft's rail has it (WorkUsagePie): a 36 px tile rounded 10 that lets what it holds hang out of it, and over
  // its bottom left corner a disc 2 px wider than the ring all round, cutting what it holds to its round box, hung 2 px
  // past the tile's left edge and below its bottom; the ring 2 px into the disc (`inset`)
  private def hung(ring: RenderNode, d: Double): RenderNode = {
    val box = Nodes.container()
    val tile = Nodes.container()
    tile.setX(2.0)
    tile.setY(2.0 - 25.0)
    tile.setWidth(36.0)
    tile.setHeight(36.0)
    tile.setBackgroundColor("#cccccc")
    tile.setRadius(10.0)
    tile.setBoxClip(false, 36.0, 36.0)
    val disc = Nodes.container()
    disc.setX(-2.0)
    disc.setY(23.0)
    disc.setWidth(d + 4.0)
    disc.setHeight(d + 4.0)
    disc.setBackgroundColor("#eeeeee")
    disc.setRadius(d / 2.0 + 2.0)
    disc.setBoxClip(true, d + 4.0, d + 4.0)
    disc.append(ring)
    tile.append(disc)
    box.append(tile)
    box
  }

  "A ring" should {
    "be lit clockwise from the top as far as its fraction, as a pie and thin, at every size" in {
      everyZoom(plain) shouldBe Nil
    }

    "be drawn so with the app drawn larger, its halves meeting a fraction of a pixel along" in {
      drawn(plain, zoom = 1.1) shouldBe Nil
    }

    "be drawn so on a disc that cuts what it holds to its round box, as a tile's pie is" in {
      everyZoom { (ring, d) =>
        val disc = Nodes.container()
        disc.setBackgroundColor("#eeeeee")
        disc.setRadius(d / 2.0 + 4.0)
        disc.setBoxClip(true, d + 8.0, d + 8.0)
        disc.append(ring)
        disc
      } shouldBe Nil
    }

    "be drawn so on a disc hung past the corner of a tile that lets it out, as Voidcraft's rail draws a CPU's pie" in {
      everyZoom(hung, inset = 2.0) shouldBe Nil
      drawn(hung, zoom = 1.1, inset = 2.0) shouldBe Nil
    }

    "be drawn so in a box seen through, as one fading in is" in {
      everyZoom { (ring, _) =>
        val box = Nodes.container()
        box.setOpacity(0.99)
        box.append(ring)
        box
      } shouldBe Nil
    }
  }
}
