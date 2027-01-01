package everyui.map

/** A map's heat (`HeatField`, `HeatLayer`): the field's outlines closed and where they should be, drawn once for a pan
  * and a small zoom, and out of the way where there is none. */
class MapHeatSpec extends MapSpecs {
  private def numbers(p: everyui.draw.Path): Vector[Double] = p.ops.toVector.flatMap(_.values)

  "A field" should {
    "be outlined by a ring round each warm place, the same distance from it all round" in {
      val f = HeatField.over(200.0, 200.0, 5.0)
      f.add(60.0, 100.0, 1.0, 40.0)
      f.add(160.0, 100.0, 1.0, 40.0)
      f.ready(0.1) shouldBe true
      val ring = f.outline(0.25)
      ring.ops.count(_.kind == "M") shouldBe 2
      ring.ops.count(_.kind == "Z") shouldBe 2
      // (1 - d² / r²)² is a quarter where d is r / √2
      val n = numbers(ring)
      n.grouped(2).foreach { p =>
        val from = math.min(math.hypot(p(0) - 60.0, p(1) - 100.0), math.hypot(p(0) - 160.0, p(1) - 100.0))
        from shouldBe 40.0 / math.sqrt(2.0) +- 1.0
      }
      // a level again asks no more of it, and one warmer than any is empty
      f.outline(0.25).ops.length shouldBe ring.ops.length
      f.outline(1.5).isEmpty shouldBe true
    }
    "add up where places are close, and leave a hole within a ring of them" in {
      val f = HeatField.over(400.0, 400.0, 5.0)
      (0 until 24).foreach { i =>
        val a = i * math.Pi / 12.0
        f.add(200.0 + 120.0 * math.cos(a), 200.0 + 120.0 * math.sin(a), 1.0, 40.0)
      }
      f.ready(0.5) shouldBe true
      f.outline(0.5).ops.count(_.kind == "M") shouldBe 2
    }
    "close along the frame's edge" in {
      val f = HeatField.over(100.0, 100.0, 5.0)
      f.add(0.0, 50.0, 1.0, 40.0)
      f.ready(0.2) shouldBe true
      val p = f.outline(0.2)
      p.ops.count(_.kind == "M") shouldBe 1
      p.ops.last.kind shouldBe "Z"
    }
    "be outlined at each level through every edge the level lies on, once" in {
      val f = HeatField.over(300.0, 200.0, 5.0)
      val places = new scala.util.Random(7)
      (0 until 60).foreach(_ => f.add(places.nextDouble() * 300.0, places.nextDouble() * 200.0, 0.2 + places.nextDouble(),
        30.0))
      f.ready(0.1) shouldBe true
      (1 to 16).foreach { k =>
        val level = k * 0.15
        def parted(i: Int, j: Int, m: Int, n: Int): Boolean = (f.at(i, j) >= level) != (f.at(m, n) >= level)
        val edges = (for (j <- 0 until f.down; i <- 0 until f.across) yield
          (if (i + 1 < f.across && parted(i, j, i + 1, j)) 1 else 0) +
            (if (j + 1 < f.down && parted(i, j, i, j + 1)) 1 else 0)).sum
        val ops = f.outline(level).ops
        withClue(level.toString + ": ")(ops.count(o => o.kind == "M" || o.kind == "L") shouldBe edges)
        ops.count(_.kind == "M") shouldBe ops.count(_.kind == "Z")
      }
    }
  }

  "A map's heat" should {
    "be worked out once for a pan and a small zoom" in {
      val m = map()
      onScreen(m) {
        fx(m.heatDrawn.visible()) shouldBe false
        fx(m.heatWorked) shouldBe 0
        fx(m.heat @= Some(MapHeat(Vector(HeatPoint(at(256.0, 192.0), 3.0), HeatPoint(at(300.0, 192.0))))))
        fx(m.heatDrawn.visible()) shouldBe true
        fx(m.heatDrawn.figures().length) should be > 8
        fx(m.heatWorked) shouldBe 1
        fx(m.canvas.panBy(40.0, 20.0))
        fx(m.canvas.zoomBy(1.05, 256.0, 192.0))
        fx(m.heatWorked) shouldBe 1
        fx(m.heatDrawn.scale()) shouldBe 1.05 +- 1e-9
        fx(m.canvas.zoomBy(2.0, 256.0, 192.0))
        fx(m.heatWorked) shouldBe 2
        fx(m.heat @= None)
        fx(m.heatDrawn.visible()) shouldBe false
      }
    }
    "lie where its points are, moved and scaled with the map" in {
      val m = map()
      onScreen(m) {
        fx(m.heat @= Some(MapHeat(Vector(HeatPoint(at(300.0, 200.0))))))
        def middle: (Double, Double) = fx {
          val d = m.heatDrawn
          val n = numbers(d.figures().head.path).grouped(2).toVector
          val x = (n.map(_(0)).min + n.map(_(0)).max) / 2.0
          val y = (n.map(_(1)).min + n.map(_(1)).max) / 2.0
          val (w, h, k) = (d.size.width(), d.size.height(), d.scale())
          (m.canvas.layer.position.left() + d.position.left() + w / 2.0 + (x - w / 2.0) * k,
            m.canvas.layer.position.top() + d.position.top() + h / 2.0 + (y - h / 2.0) * k)
        }
        def near(): Unit = {
          val (x, y) = fx(m.toScreen(at(300.0, 200.0)))
          middle._1 shouldBe x +- 1.5
          middle._2 shouldBe y +- 1.5
        }
        near()
        fx(m.canvas.zoomBy(1.06, 0.0, 0.0))
        near()
        fx(m.canvas.panBy(-60.0, 30.0))
        near()
      }
    }
    "keep to its zooms, and its colours to a pan" in {
      val m = map()
      onScreen(m) {
        fx(m.heat @= Some(MapHeat(Vector(HeatPoint(at(256.0, 192.0))), until = Some(12.0))))
        fx(m.setView(at(256.0, 192.0), 12.0))
        fx(m.heatDrawn.visible()) shouldBe false
        MapHeat(Vector.empty).colourAt(0.0) shouldBe MapHeat.warm.head
        MapHeat(Vector.empty).colourAt(1.0) shouldBe MapHeat.warm.last
      }
    }
  }
}
