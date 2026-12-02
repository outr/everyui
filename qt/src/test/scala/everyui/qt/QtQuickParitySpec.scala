package everyui.qt

import everyui.render.{Nodes, RenderNode}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The quick renderer draws what raster draws (DESIGN.md: "The Qt layer's two renderers"): the same tree drawn both
  * ways in one run, the quick window's pixels (`eui_screenshot`) against raster's widgets beside its items
  * (`eui_test_raster`), for boxes, corners, borders, the shadows and focus rings round children, gradients, pictures,
  * clips, transforms, seen-through groups and words. Run where quick draws (`qt/quickTest`, `qtJvm/quickTest`: at 1
  * and 1.75 screen pixels to the window's), and cancelled under raster, which would compare raster with itself. A pixel
  * matches where its channels are each within a few levels of raster's; one that does not is let pass only as
  * anti-aliasing: its colour within the range raster draws round it (its pixel and the eight about it), as an edge a
  * fraction of a pixel along would be. */
class QtQuickParitySpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val quick = sys.env.get("EVERYUI_QT_RENDERER").contains("quick")
  private val close = 10   // levels a channel may differ by anywhere (a gradient's ramp, a picture's filtering)
  private val slack = 12   // and past raster's range about it, at an edge

  private def pixels(take: String => Int): (Array[Int], Int, Int) = {
    val file = java.io.File.createTempFile("everyui-parity", ".png")
    try {
      take(file.getAbsolutePath) shouldBe 0
      QtOnDisplay.decode(file)
    } finally file.delete()
  }

  /** Where `quick` differs from `raster` past anti-aliasing: each such pixel, at most `limit` of them described. */
  private def unlike(raster: (Array[Int], Int, Int), quick: (Array[Int], Int, Int), limit: Int = 8): List[String] = {
    val (r, w, h) = raster
    val (q, qw, qh) = quick
    if (w != qw || h != qh) return List(s"raster drew ${w}x$h, quick ${qw}x$qh")
    def channel(p: Int, c: Int): Int = (p >> (c * 8)) & 0xff
    val found = List.newBuilder[String]
    var count = 0
    for (y <- 0 until h; x <- 0 until w) {
      val rp = r(y * w + x)
      val qp = q(y * w + x)
      val near = (0 until 4).forall(c => math.abs(channel(rp, c) - channel(qp, c)) <= close)
      if (!near) {
        val edge = (0 until 4).forall { c =>
          var lo = 255
          var hi = 0
          for (dy <- -1 to 1; dx <- -1 to 1) {
            val nx = math.min(w - 1, math.max(0, x + dx))
            val ny = math.min(h - 1, math.max(0, y + dy))
            val v = channel(r(ny * w + nx), c)
            lo = math.min(lo, v)
            hi = math.max(hi, v)
          }
          val v = channel(qp, c)
          v >= lo - slack && v <= hi + slack
        }
        if (!edge) {
          count += 1
          if (count <= limit) found += f"($x%d, $y%d): raster #${rp & 0xffffffffL}%08x, quick #${qp & 0xffffffffL}%08x"
        }
      }
    }
    val listed = found.result()
    if (count > limit) listed :+ s"and ${count - limit} more" else listed
  }

  private val made = scala.collection.mutable.ListBuffer.empty[RenderNode]
  private def box(in: RenderNode, x: Double, y: Double, w: Double, h: Double, colour: String = ""): RenderNode = {
    val n = Nodes.container()
    n.setX(x)
    n.setY(y)
    n.setWidth(w)
    n.setHeight(h)
    if (colour.nonEmpty) n.setBackgroundColor(colour)
    in.append(n)
    made += n
    n
  }
  private def words(in: RenderNode, text: String, x: Double, y: Double, size: Double, family: String = "Open Sans",
                    weight: Int = 400): RenderNode = {
    val n = Nodes.text()
    n.setFont(family, weight, size)
    n.setText(text)
    n.setColor("#1d2433")
    n.setX(x)
    n.setY(y)
    in.append(n)
    made += n
    n
  }

  /** `scene` drawn on a white page over the window, both ways: what differs past anti-aliasing. */
  private def drawn(scene: RenderNode => Unit): List[String] = {
    assume(quick, "the quick renderer draws this run (EVERYUI_QT_RENDERER=quick, qt/quickTest)")
    Abi.eui_window(0L, 800, 600, 1)
    val page = box(QtLayerSpec.rootNode, 0, 0, 800, 600, "#ffffff")
    try {
      scene(page)
      Abi.eui_test_pump(120.0)
      unlike(pixels(Abi.eui_test_raster), pixels(Abi.eui_screenshot))
    } finally {
      page.dispose()
      made.foreach(_.dispose())
      made.clear()
    }
  }

  "The quick renderer" should {
    "fill boxes as raster does, at whole pixels and between them" in {
      drawn { page =>
        box(page, 20, 20, 120, 60, "#3366cc")
        box(page, 160.5, 20.25, 120.5, 60.75, "#cc3366")
        box(page, 300, 20, 120, 60, "#80208040")   // seen through
        box(page, 440.3, 20.7, 3, 3, "#000000")
      } shouldBe Nil
    }

    "round corners and draw borders as raster does" in {
      drawn { page =>
        box(page, 20, 20, 120, 80, "#3366cc").setRadius(16.0)
        val bordered = box(page, 160, 20, 120, 80, "#ffffff")
        bordered.setRadius(12.0)
        bordered.setBorder(3.0, "#ff9900")
        val pill = box(page, 300.5, 20.5, 160, 40, "#22aa66")
        pill.setRadius(20.0)
        pill.setBorder(1.0, "#00000080")
        val only = box(page, 480, 20, 100, 100)
        only.setRadius(50.0)
        only.setBorder(2.0, "#202020")
        box(page, 600, 20, 30, 30, "#ff0000").setRadius(100.0)   // a radius past half its size: a circle
      } shouldBe Nil
    }

    "draw a child's shadow and focus ring over the fill and border of the box it is in, under the child" in {
      drawn { page =>
        val card = box(page, 20, 20, 300, 200, "#e0e0e0")
        card.setRadius(8.0)
        card.setBorder(2.0, "#909090")
        val child = box(card, 50, 50, 100, 60, "#3366cc")
        child.setShadow(0, 14, 4, "#000000")
        child.setFocusRing("#ff0000", 0.0, 3.0, 3.0)
        val round = box(card, 180, 40, 80, 80, "#22aa66")
        round.setRadius(16.0)
        round.setShadow(0, 4, 12, "#00000080")
        round.setFocusRing("#1d2433", 16.0, 2.0, 1.5)
      } shouldBe Nil
    }

    "paint linear and radial gradients as raster does" in {
      drawn { page =>
        box(page, 20, 20, 160, 80).setGradient(90.0, "#ff0000ff 0,#0000ffff 1")
        box(page, 200, 20, 160, 80).setGradient(135.0, "#ffcc00ff 0,#ffffffff 0.5,#00aa88ff 1")
        val radial = box(page, 380, 20, 160, 80)
        radial.setRadialGradient(80.0, 40.0, 70.0, 160.0, 80.0, "#ffffffff 0,#228822ff 1")
        radial.setRadius(24.0)
        box(page, 560, 20, 160, 80).setGradient(0.0, "#00000000 0,#000000ff 1")
      } shouldBe Nil
    }

    "draw pictures scaled to their boxes, cut to their rounded corners, as raster does" in {
      drawn { page =>
        def picture(x: Double, y: Double, w: Double, h: Double, radius: Double): Unit = {
          val n = Nodes.image("/images/everyui-mark.png", w, h)
          n.setX(x)
          n.setY(y)
          n.setWidth(w)
          n.setHeight(h)
          if (radius > 0) n.setRadius(radius)
          page.append(n)
          made += n
        }
        picture(20, 20, 96, 96, 0)
        picture(140, 20, 96, 96, 24)
        picture(260.5, 20.5, 48, 48, 8)
        picture(340, 20, 200, 60, 0)
      } shouldBe Nil
    }

    "clip what boxes hold, to their rounded corners too, as raster does" in {
      drawn { page =>
        val square = box(page, 20, 20, 120, 80, "#dddddd")
        square.setBoxClip(true, 120.0, 80.0)
        box(square, -20, -20, 80, 80, "#22aa22")
        box(square, 90, 50, 80, 80, "#2222aa")
        val round = box(page, 160, 20, 120, 80, "#dddddd")
        round.setRadius(24.0)
        round.setBoxClip(true, 120.0, 80.0)
        box(round, -20, -20, 80, 80, "#22aa22")
        box(round, 70, 40, 80, 80, "#aa2222")
        val inside = box(page, 300, 20, 120, 80, "#dddddd")   // nothing reaches its corners: no cut needed
        inside.setRadius(12.0)
        inside.setBoxClip(true, 120.0, 80.0)
        box(inside, 30, 20, 60, 40, "#aa22aa")
      } shouldBe Nil
    }

    "turn and scale boxes about their middles as raster does" in {
      drawn { page =>
        box(page, 40, 40, 80, 40, "#cc3366").setRotation(math.Pi / 8)
        val bigger = box(page, 200, 40, 60, 40, "#3366cc")
        bigger.setScale(1.5)
        val turned = box(page, 340, 30, 80, 60, "#22aa66")
        turned.setRadius(12.0)
        turned.setRotation(-math.Pi / 6)
        val holder = box(page, 480, 30, 100, 80, "#eeeeee")
        holder.setRotation(math.Pi / 12)
        box(holder, 10, 10, 40, 40, "#aa2222")
      } shouldBe Nil
    }

    "see through a box as a whole, as raster draws it apart and fades it" in {
      drawn { page =>
        val group = box(page, 20, 20, 160, 100, "#000000")
        group.setOpacity(0.5)
        box(group, 10, 10, 70, 70, "#ff0000")
        box(group, 50, 30, 70, 70, "#0000ff")
        val lent = box(page, 220, 20, 100, 100)   // one thing in it: its opacity lent to it
        lent.setOpacity(0.4)
        box(lent, 10, 10, 80, 80, "#22aa66")
        val faded = box(page, 360, 20, 80, 80, "#3366cc")
        faded.setOpacity(0.25)
      } shouldBe Nil
    }

    "draw words as raster does: sizes, weights, wrapping, lines and directions" in {
      drawn { page =>
        words(page, "Hello, quick and raster", 20, 20, 12.5)
        words(page, "Open Sans at 14, the system's default", 20, 50, 14.0)
        words(page, "Bold words, 20", 20, 80, 20.0, weight = 700)
        words(page, "مرحبا بالعالم — עברית", 20, 120, 16.0).setTextDirection("rtl")
        val wrapped = words(page, "Words that wrap at their width onto more lines than one, as a paragraph does.", 20,
          160, 13.0)
        wrapped.setWhiteSpace("normal")
        wrapped.setWidth(220.0)
        val tall = words(page, "A line 28 tall", 300, 160, 13.0)
        tall.setLineHeight(28.0)
        words(page, "Fallback: 漢字 かな ✓", 300.5, 220.25, 15.0)
      } shouldBe Nil
    }
  }
}
