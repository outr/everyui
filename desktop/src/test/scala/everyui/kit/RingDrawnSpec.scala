package everyui.kit

import everyui.render.{Nodes, Platform, RenderNode}
import everyui.{Color, FxSpec}
import reactify.*

/** A `Ring` as the JavaFX window draws it: lit clockwise from the top as far as its fraction, at every size an app draws
  * one (a tile's 11 px pie to a 48 px dial), as a pie (its stroke its radius) and as a thin ring, on a page, on a disc
  * that clips, seen through, and with the app drawn larger. Each is sampled at the middle of its lit part and of its
  * track; lit less than half of the way, down the line between its halves below its middle, where only track is; lit
  * more than half, either side of that line, where both halves are lit and no seam of the track may show between them;
  * and just outside its round edge, down the left of it below the middle, where nothing of it may be (JavaFX drew a
  * notch there, square, on every pie). */
class RingDrawnSpec extends FxSpec {
  private val lit = "#ff0000"
  private val track = "#0000ff"

  // whether a pixel is more the lit colour (red) or the track's (blue), smoothed edges and all; all lit, as a pixel the
  // lit colour covers whole is; and the page's white (or a disc's light grey)
  private def red(p: Int): Boolean = ((p >> 16) & 0xff) > (p & 0xff) + 40
  private def blue(p: Int): Boolean = (p & 0xff) > ((p >> 16) & 0xff) + 40
  private def allRed(p: Int): Boolean = ((p >> 16) & 0xff) >= 224 && (p & 0xff) <= 32
  private def white(p: Int): Boolean = (p & 0xff) >= 224 && ((p >> 8) & 0xff) >= 224 && ((p >> 16) & 0xff) >= 224

  // every ring drawn in a box that `hold` makes of its own, the app drawn `zoom` times its size: what is drawn wrong
  private def drawn(hold: (RenderNode, Double) => RenderNode, zoom: Double = 1.0, inset: Double = 4.0): List[String] = {
    val (rings, page) = fx {
      Platform.setUiScale(zoom)
      val page = Nodes.container()
      page.setWidth(800.0)
      page.setHeight(600.0)
      page.setBackgroundColor("#ffffff")
      val rings = for {
        (d, row) <- List(11.0, 16.0, 24.0, 48.0).zipWithIndex
        (pie, side) <- List(true, false).zipWithIndex
        (f, column) <- List(0.05, 0.25, 0.5, 0.9).zipWithIndex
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
        // its centre, its radius along the stroke's middle and its outer radius, and its fraction
        (d, pie, f, x + d / 2.0, y + d / 2.0, if (pie) d * 0.375 else d / 2.0 - stroke / 2.0, ring, box)
      }
      Nodes.root().append(page)
      (rings, page)
    }
    try {
      val (shot, width) = fx {
        val image = window.snapshot(null)
        val reader = image.getPixelReader
        val w = image.getWidth.toInt
        ((0 until image.getHeight.toInt).flatMap(y => (0 until w).map(x => reader.getArgb(x, y))).toArray, w)
      }
      def pixel(x: Double, y: Double): Int = shot(math.floor(y * zoom).toInt * width + math.floor(x * zoom).toInt)
      def at(cx: Double, cy: Double, radius: Double, turn: Double): Int = {
        val a = turn * 2.0 * math.Pi
        pixel(cx + radius * math.sin(a), cy - radius * math.cos(a))
      }
      rings.flatMap { case (d, pie, f, cx, cy, radius, _, _) =>
        val what = (if (pie) "pie " else "ring ") + d.toInt + " px at " + f
        val litAt = at(cx, cy, radius, f / 2.0)
        val trackAt = at(cx, cy, radius, f + (1.0 - f) / 2.0)
        // lit less than half of the way, it is all track below its middle, a pixel either side of the line between halves
        val sliver = if (f >= 0.5) None else (-1 to 1).map(dx => pixel(cx + dx / zoom, cy + radius)).find(red)
        // lit more, a pie is all lit there, on the line and either side of it: no seam where the halves meet
        val seam = if (f <= 0.5 || !pie) None
          else List(-0.5, 0.0, 0.5).map(dx => pixel(cx + dx / zoom, cy + radius)).find(p => !allRed(p))
        // a pixel and a fifth outside its edge, round its left from the middle down: the page
        val outside = (0 to 24).map { i =>
          val a = math.toRadians(i * 2.5)
          val out = d / 2.0 + 1.2 / zoom
          pixel(cx - out * math.cos(a), cy + out * math.sin(a))
        }.find(p => !white(p))
        List(
          if (red(litAt)) None else Some(what + ": lit part " + (litAt & 0xffffff).toHexString),
          if (blue(trackAt)) None else Some(what + ": track " + (trackAt & 0xffffff).toHexString),
          sliver.map(p => what + ": lit below its middle " + (p & 0xffffff).toHexString),
          seam.map(p => what + ": a seam between its halves " + (p & 0xffffff).toHexString),
          outside.map(p => what + ": drawn past its left edge " + (p & 0xffffff).toHexString)
        ).flatten
      }
    } finally fx {
      page.remove()
      Platform.setUiScale(1.0)
    }
  }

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
      drawn(plain) shouldBe Nil
    }

    "be drawn so with the app drawn larger, its halves meeting a fraction of a pixel along" in {
      drawn(plain, zoom = 1.1) shouldBe Nil
    }

    "be drawn so on a disc that cuts what it holds to its round box, as a tile's pie is" in {
      drawn { (ring, d) =>
        val disc = Nodes.container()
        disc.setBackgroundColor("#eeeeee")
        disc.setRadius(d / 2.0 + 4.0)
        disc.setBoxClip(true, d + 8.0, d + 8.0)
        disc.append(ring)
        disc
      } shouldBe Nil
    }

    "be drawn so on a disc hung past the corner of a tile that lets it out, as Voidcraft's rail draws a CPU's pie" in {
      drawn(hung, inset = 2.0) shouldBe Nil
      drawn(hung, zoom = 1.1, inset = 2.0) shouldBe Nil
    }

    "be drawn so in a box seen through, as one fading in is" in {
      drawn { (ring, _) =>
        val box = Nodes.container()
        box.setOpacity(0.99)
        box.append(ring)
        box
      } shouldBe Nil
    }
  }
}
