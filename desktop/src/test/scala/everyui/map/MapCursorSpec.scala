package everyui.map

import everyui.focus.Focus
import everyui.map.MapFeature.{ClusterFeature, MarkerFeature, ShapeFeature}

/** The keys among a map's markers and shapes (`MapCursor`): the order they go in, what is said and brought into view,
  * Enter as a click, and the focus kept as what it is on is drawn again, gathered, or taken away; and the one the app
  * has `selected`. */
class MapCursorSpec extends MapSpecs {
  private def on(m: MapView): Option[String] = fx(m.focusedFeature.map(_.key))
  private def said(m: MapView): String = fx(Focus.focused().map(_.semantics().label).getOrElse(""))

  "The keys on a map" should {
    "go through its markers and then its shapes as given, each said by its label, and leave either way" in {
      val m = map()
      fx {
        m.markers @= Vector(marker("b", 300.0, 200.0, "Bay"), marker("a", 100.0, 100.0, "Ash"),
          marker("quiet", 200.0, 100.0).copy(hits = false))
        m.shapes @= Vector(MapShape.polygon("field", Vector(at(150.0, 250.0), at(250.0, 250.0), at(250.0, 300.0)),
          MapStyle(fill = Some(everyui.Color.Red)), label = "Field"))
      }
      onScreen(m) {
        fx(m.canvas.focus())
        press("Tab")
        on(m) shouldBe Some("b")
        said(m) shouldBe "Bay"
        press("ArrowRight")
        said(m) shouldBe "Ash"
        press("ArrowDown")
        on(m) shouldBe Some("field")
        said(m) shouldBe "Field"
        // past the last the key is not the map's
        fx(m.stepFeature(1).isEmpty) shouldBe true
        press("Home")
        on(m) shouldBe Some("b")
        press("End")
        on(m) shouldBe Some("field")
        press("Home")
        press("ArrowLeft")
        fx(m.canvas.focused()) shouldBe true
        on(m) shouldBe None
      }
    }
    "go by place, or by the app's list, where it says so" in {
      val m = map()
      fx {
        m.markers @= Vector(marker("low", 100.0, 300.0), marker("right", 400.0, 60.0), marker("left", 100.0, 62.0))
        m.order @= MapOrder.ByPlace
      }
      onScreen(m) {
        fx(m.stops.map(_.keys.head)) shouldBe Vector("left", "right", "low")
        fx(m.order @= MapOrder.ByKey(Vector("right", "low")))
        fx(m.stops.map(_.keys.head)) shouldBe Vector("right", "low", "left")
      }
    }
    "press what they are on as a click does, and take no focus where there is nothing" in {
      val m = map()
      var heard: List[MapClick] = Nil
      fx(m.clicked.attach(c => heard = c :: heard))
      onScreen(m) {
        fx(m.focusFeature()) shouldBe false
        fx(m.markers @= Vector(marker("a", 100.0, 100.0, "Ash")))
        fx(m.focusFeature("nowhere")) shouldBe false
        fx(m.focusFeature("a")) shouldBe true
        press("Enter")
        heard.map(_.feature.map(_.key)) shouldBe List(Some("a"))
        heard.head.at.lat shouldBe at(100.0, 100.0).lat +- 1e-6
        // the last of them gone, the focus is the map's
        fx(m.markers @= Vector.empty)
        fx(m.canvas.focused()) shouldBe true
      }
    }
    "bring what they come to into view" in {
      val m = map()
      fx(m.markers @= Vector(marker("near", 100.0, 100.0), marker("far", 2000.0, 100.0)))
      onScreen(m) {
        fx(m.focusFeature()) shouldBe true
        on(m) shouldBe Some("near")
        press("ArrowRight")
        on(m) shouldBe Some("far")
        fx(m.bounds()).contains(at(2000.0, 100.0)) shouldBe true
        fx(m.zoom()) shouldBe 10.0 +- 1e-9
      }
    }
    "stay as a marker is given again, gathered into a cluster and parted from it" in {
      val m = map()
      fx {
        m.cluster @= Some(MapCluster(until = 14.0))
        m.markers @= Vector(marker("a", 250.0, 190.0, "Ash"), marker("b", 262.0, 194.0, "Bay"))
        m.setView(at(256.0, 192.0), 15.0)
      }
      onScreen(m) {
        fx(m.focusFeature("b")) shouldBe true
        said(m) shouldBe "Bay"
        fx(m.markers @= m.markers().map(k => k.copy(label = k.label + "!")))
        said(m) shouldBe "Bay!"
        fx(m.setView(at(256.0, 192.0), 6.0))
        fx(m.focusedFeature.exists { case ClusterFeature(_, ms, _) => ms.length == 2; case _ => false }) shouldBe true
        said(m) shouldBe "2 markers"
        fx(m.setView(at(256.0, 192.0), 15.0))
        on(m) shouldBe Some("b")
        // a cluster opens
        fx(m.setView(at(256.0, 192.0), 6.0))
        press("Enter")
        fx(m.zoom()) should be > 6.0
        fx(m.focusedFeature.nonEmpty) shouldBe true
      }
    }
    "leave the focus on the map for a click of the pointer, and go on from what it clicked" in {
      val m = map()
      fx(m.markers @= Vector(marker("a", 100.0, 100.0), marker("b", 300.0, 200.0)))
      onScreen(m) {
        clickAt(m, 300.0, 200.0)
        fx(m.canvas.focused()) shouldBe true
        on(m) shouldBe None
        press("Tab")
        on(m) shouldBe Some("b")
      }
    }
  }

  "The one selected" should {
    "be drawn over the rest and found first, and never be gathered" in {
      val m = map()
      fx(m.markers @= Vector(marker("a", 200.0, 200.0), marker("b", 205.0, 200.0)))
      onScreen(m) {
        fx(m.featureAt(202.0, 200.0)).map(_.key) shouldBe Some("b")
        fx(m.selected @= Some("a"))
        fx(m.featureAt(202.0, 200.0)).map(_.key) shouldBe Some("a")
        fx {
          m.markers @= m.markers() :+ marker("c", 208.0, 200.0)
          m.cluster @= Some(MapCluster(cell = 512.0))
        }
        val shown = fx(m.stops)
        shown.exists(_.feature match { case MarkerFeature(k) => k.key == "a"; case _ => false }) shouldBe true
        shown.exists(_.keys.length == 3) shouldBe false
      }
    }
    "be brought into view when the app sets it, as soon as it is there, and not from within a click" in {
      val m = map()
      onScreen(m) {
        fx(m.selected @= Some("far"))
        val before = fx(m.canvas.view())
        fx(m.markers @= Vector(marker("far", 2000.0, 100.0), marker("edge", 505.0, 200.0)))
        fx(m.canvas.view()) should not be before
        fx(m.bounds()).contains(at(2000.0, 100.0)) shouldBe true
        fx(m.setView(LatLng(35.0, -97.0), 10.0))
        fx(m.clicked.attach(c => m.selected @= c.feature.map(_.key)))
        val still = fx(m.canvas.view())
        clickAt(m, 500.0, 200.0)
        fx(m.selected()) shouldBe Some("edge")
        fx(m.canvas.view()) shouldBe still
      }
    }
    "be a shape too, seen whole" in {
      val m = map()
      fx(m.shapes @= Vector(MapShape.polygon("wide", Vector(at(-900.0, 0.0), at(1900.0, 0.0), at(1900.0, 300.0)),
        MapStyle(fill = Some(everyui.Color.Red)))))
      onScreen(m) {
        fx(m.selected @= Some("wide"))
        val b = fx(m.bounds())
        b.contains(at(-899.0, 0.0)) shouldBe true
        b.contains(at(1899.0, 299.0)) shouldBe true
        fx(m.stops.head.feature) shouldBe a[ShapeFeature]
      }
    }
  }
}
