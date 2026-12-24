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

  // each case's two pictures, kept to look at (target/qt-<edition>/everyui-qt-parity/<scale>/<case>-raster.png and -quick.png)
  private val kept = SpecTarget("everyui-qt-parity/" + sys.env.getOrElse("QT_SCALE_FACTOR", "1")).getAbsoluteFile
  private var cases = 0
  private def pixels(take: String => Int, name: String): (Array[Int], Int, Int) = {
    kept.mkdirs()
    val file = new java.io.File(kept, cases.toString + "-" + name + ".png")
    take(file.getAbsolutePath) shouldBe 0
    QtOnDisplay.decode(file)
  }

  /** How many times a node has been given a picture's pixels (`eui_image_report`'s shown, decoded off the drawing thread,
    * and there, read on it). */
  private def picturesTaken: Long = {
    val report = Abi.eui_image_report()
    def count(word: String): Long = (word + " (\\d+)").r.findFirstMatchIn(report).map(_.group(1).toLong).getOrElse(0L)
    count("shown") + count("there")
  }

  /** Where `quick` differs from `raster` past anti-aliasing (QtPixels). */
  private def unlike(raster: (Array[Int], Int, Int), quick: (Array[Int], Int, Int), limit: Int = 8): List[String] =
    QtPixels.unlike(raster, quick, limit, close, slack)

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

  /** `scene` drawn on a white page over the window, both ways: what differs past anti-aliasing; and, where the screen's
    * pixels are the window's (a run at 1), within each of `level` (left, top, right, bottom in the window) what differs
    * by more than a level, anti-aliased or not. */
  private def drawn(scene: RenderNode => Unit, level: Seq[(Int, Int, Int, Int)] = Nil): List[String] = {
    assume(quick, "the quick renderer draws this run (EVERYUI_QT_RENDERER=quick on a display of its own: test and quickTest)")
    Abi.eui_window(0L, 800, 600, 1)
    val page = box(QtLayerSpec.rootNode, 0, 0, 800, 600, "#ffffff")
    try {
      scene(page)
      Abi.eui_test_pump(120.0)
      cases += 1
      val raster = pixels(Abi.eui_test_raster, "raster")
      val drawnQuick = pixels(Abi.eui_screenshot, "quick")
      // (a pixel of `level`'s off by more than a level in any channel)
      def off(r: (Int, Int, Int, Int)): List[String] = {
        val (l, t, right, bottom) = r
        val found = for {
          y <- (t until bottom).toList
          x <- l until right
          a = raster._1(y * raster._2 + x)
          b = drawnQuick._1(y * raster._2 + x)
          if (0 until 4).exists(c => math.abs(((a >> (c * 8)) & 0xff) - ((b >> (c * 8)) & 0xff)) > 1)
        } yield f"($x%d, $y%d): raster #${a & 0xffffffffL}%08x, quick #${b & 0xffffffffL}%08x"
        found.take(4) ++ (if (found.size > 4) List(s"and ${found.size - 4} more in $r") else Nil)
      }
      unlike(raster, drawnQuick) ++ (if (raster._2 != 800) Nil else level.toList.flatMap(off))
    } finally {
      page.dispose()
      made.foreach(_.dispose())
      made.clear()
    }
  }

  /** `drawn`, `level` held to a level where the screen's pixels are the window's. */
  private def drawnTo(level: (Int, Int, Int, Int)*)(scene: RenderNode => Unit): List[String] = drawn(scene, level)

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

    "draw the shadows and focus rings round children child by child, a later one's shadow over an earlier one's ring" in {
      drawn { page =>
        val card = box(page, 20, 20, 400, 200, "#f0f0f0")
        // a ring round the first, and the second's dark shadow cast leftwards over it: raster paints each child's
        // shadow and then its ring in turn, so the shadow lies over the ring
        val first = box(card, 30, 40, 80, 60, "#3366cc")
        first.setFocusRing("#ff0000", 0.0, 4.0, 3.0)
        val second = box(card, 124, 40, 80, 60, "#22aa66")
        second.setShadow(-14, 0, 1, "#000000")
        second.setFocusRing("#ff9900", 6.0, 3.0, 2.0)
        val third = box(card, 216, 40, 80, 60, "#cc3366")
        third.setRadius(10.0)
        third.setShadow(-16, 6, 3, "#000000c0")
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

    "see through a box as a whole with what spills past it, turned or not, as raster does" in {
      drawn { page =>
        // what it holds hangs out of it on every side (it does not clip): drawn apart with all of it, turned about its
        // own box's middle, not the middle of what spills
        def spilling(x: Double, y: Double, turn: Double): Unit = {
          val group = box(page, x, y, 100, 70, "#202020")
          group.setOpacity(0.6)
          if (turn != 0) group.setRotation(turn)
          box(group, -18, 10, 60, 40, "#ff3300")
          box(group, 70, 42.5, 50, 46, "#0066ff")
          box(group, 30, -20, 30, 30, "#00aa44")
        }
        spilling(40, 60, 0)
        spilling(240.5, 60.25, math.Pi / 9)
        spilling(440, 60, -math.Pi / 5)
      } shouldBe Nil
    }

    "blur what a box holds, a picture and words as raster does, faded and tinted too" in {
      // (to the level at 1, where nothing between the screen's pixels is sampled: raster's three passes each rounded down,
      // as quick's blur rounds them; before, a kernel of the three's weights was a level or so brighter: 1,933 of the box's
      // pixels and 1,143 of the picture's past one, the backdrop's 11,418 at whole pixels and between them. The
      // backdrop and the rounded box, whose edges fall between pixels, are held as the rest are)
      drawnTo((10, 10, 190, 130), (372, 10, 510, 130), (512, 10, 650, 130), (10, 150, 126, 266), (130, 165, 330, 230)) { page =>
        val held = box(page, 20, 20, 160, 100, "#3366cc")
        box(held, 20, 20, 60, 40, "#ff3300")
        box(held, 90, 50, 50, 30, "#ffffff")
        held.setBlur(6.0)
        // a backdrop: its edges are as raster's, the blur reading no farther than what it holds
        val backdrop = box(page, 200.5, 20.5, 160, 100)
        backdrop.setGradient(90.0, "#ff0000ff 0,#0000ffff 1")
        box(backdrop, 60, 30, 40, 40, "#ffffff")
        backdrop.setBlur(12.0)
        val faded = box(page, 380, 20, 120, 100, "#22aa66")
        box(faded, 30, 30, 60, 40, "#202020")
        faded.setOpacity(0.5)
        faded.setBlur(4.0)
        val tinted = box(page, 520, 20, 120, 100, "#ffcc00")
        box(tinted, 20, 20, 50, 50, "#000000")
        tinted.setTint("#4000ff80")
        tinted.setBlur(3.0)
        val taken = picturesTaken
        val pic = Nodes.image("/images/everyui-mark.png", 96, 96)
        pic.setX(20)
        pic.setY(160)
        pic.setWidth(96)
        pic.setHeight(96)
        pic.setBlur(5.0)
        page.append(pic)
        made += pic
        words(page, "Blurred words", 140, 180, 20.0).setBlur(2.0)
        val rounded = box(page, 340, 160, 120, 90, "#cc3366")
        rounded.setRadius(20.0)
        rounded.setBoxClip(true, 120.0, 90.0)
        box(rounded, -10, -10, 60, 60, "#ffffff")
        rounded.setBlur(4.0)
        // the picture given to its node before the two are drawn: it is decoded off the drawing thread, and under load
        // (a gate at a load of 40) it came after the blur's first frames, whose layers quick then drew again only from
        // what had changed in each (EuiEffectItem's Drawn: the second pass holds the first's picture); the frames pumped
        // here draw the blur first without it, as there, and the comparison is of the picture blurred, never of none
        withClue("the blurred picture was not decoded in 10 s: ") {
          Progress.pumped(10.0)(picturesTaken > taken) shouldBe true
        }
      } shouldBe Nil
    }

    "draw a player's frame fitted in its box and covering it, as raster does" in {
      drawn { page =>
        // colour bars (assets/media/bars.webm, 320 by 180), muted, held on a frame once each player shows one
        val source = "file://" + new java.io.File(QtOnDisplay.assets, "media/bars.webm").getAbsolutePath
        def player(x: Double, y: Double, w: Double, h: Double, cover: Boolean): (RenderNode, Double, Double) = {
          val v = Nodes.video()
          v.setX(x)
          v.setY(y)
          v.setWidth(w)
          v.setHeight(h)
          v.setMediaMuted(true)
          v.setMediaCover(cover)
          v.setMediaLoop(true)   // (two seconds long: on a slow machine one had ended, its picture gone, before the last began)
          v.setMediaSource(source)
          v.setMediaPlaying(true)
          page.append(v)
          made += v
          (v, x + w / 2, y + h / 2)
        }
        val players = List(player(20, 20, 300, 240, cover = false), player(340.5, 20.5, 200, 200, cover = true),
          player(560, 20, 160, 90, cover = false), player(20, 300, 120, 160, cover = true))
        // each showing a frame: its middle no longer the page's white
        def showing(): Boolean = {
          val (px, w, _) = pixels(Abi.eui_screenshot, "waiting")
          val scale = w / 800.0
          players.forall { case (_, cx, cy) =>
            (px(math.floor(cy * scale).toInt * w + math.floor(cx * scale).toInt) & 0xffffff) != 0xffffff
          }
        }
        withClue("the players showed no frame in 10 s: ") { Progress.pumped(10.0, 100.0)(showing()) shouldBe true }
        players.foreach(_._1.setMediaPlaying(false))
        Abi.eui_test_pump(400.0)
      } shouldBe Nil
    }

    "stack the children of a box made in one frame in their order, every time it is made again" in {
      // Voidcraft's rail: a tile's picture, then the marks over its corners, the tiles made again and again; the items
      // put in order one at a time in a QSet's order left a different few marks under their pictures each time
      val found = (1 to 8).toList.flatMap { round =>
        drawn { page =>
          val rail = box(page, 20, 20, 120, 560)
          (0 until 5).foreach { i =>
            val tile = box(rail, 10, 10 + i * 110, 96, 96)
            box(tile, 0, 0, 96, 96, "#3366cc").setRadius(12.0)
            box(tile, -6, -6, 17, 17, "#ff9900").setRadius(8.5)
            box(tile, 85, -6, 17, 17, "#22aa66").setRadius(8.5)
            val ring = box(tile, 85, 85, 17, 17)
            ring.setRadius(8.5)
            ring.setBorder(3.0, "#cc3366")
          }
        }.map(d => s"round $round: $d")
      }
      found shouldBe Nil
    }

    "keep a layered picture's effect with it as the marks after it are stacked, every time it is made again" in {
      // Voidcraft's rail again: a tile's picture drawn through a layer (cut to its rounded corners, faded as a whole, or
      // blurred in two passes), the layer on as the tile is made, then marks over its corners. Qt puts the layer's source
      // and effect right after the picture and moves them only as the picture moves: a mark stacked after the picture
      // alone stood between it and its effect, and the effect drew the picture over every mark
      def picture(in: RenderNode): RenderNode = {
        val n = Nodes.image("/images/everyui-mark.png", 96, 96)
        n.setWidth(96)
        n.setHeight(96)
        in.append(n)
        made += n
        n
      }
      val found = (1 to 6).toList.flatMap { round =>   // (from the second round on, made with the picture loaded)
        drawn { page =>
          val rail = box(page, 20, 20, 120, 560)
          (0 until 5).foreach { i =>
            val tile = box(rail, 10, 10 + i * 110, 96, 96)
            i % 3 match {
              case 0 =>   // round-cut: the picture reaches its box's rounded corners
                val cut = box(tile, 0, 0, 96, 96)
                cut.setRadius(24.0)
                cut.setBoxClip(true, 96.0, 96.0)
                picture(cut)
              case 1 =>   // faded as a whole: more than one thing in it
                val faded = box(tile, 0, 0, 96, 96, "#202020")
                picture(faded)
                box(faded, 30, 30, 36, 36, "#ffffff")
                faded.setOpacity(0.6)
              case _ =>   // blurred: two passes, the second pass's source and effect after the first's
                picture(tile).setBlur(3.0)
            }
            box(tile, -6, -6, 17, 17, "#ff9900").setRadius(8.5)
            box(tile, 85, -6, 17, 17, "#22aa66").setRadius(8.5)
            val ring = box(tile, 85, 85, 17, 17)
            ring.setRadius(8.5)
            ring.setBorder(3.0, "#cc3366")
          }
        }.map(d => s"round $round: $d")
      }
      found shouldBe Nil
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
