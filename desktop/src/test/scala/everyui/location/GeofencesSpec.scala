package everyui.location

import everyui.FxSpec
import everyui.async.Task
import everyui.background.{Background, BackgroundApp}
import everyui.render.Platform

/** The places' own paths (`Geofences`), on the desktop, which watches none: a place refused, and, kept as a platform that
  * watches them keeps them, positions heard and told to the app's `BackgroundApp`, a place removed as it is reached, and
  * the places kept where the location with the app closed is taken back. */
class GeofencesSpec extends FxSpec {
  private val shop = Geofence("shop", 51.5, -0.12, 200.0)
  private def at(metres: Double, minutes: Long): Position =
    Position(51.5 + metres / 111195.0, -0.12, 20.0, None, None, None, minutes * 60000L)

  private object Heard extends BackgroundApp {
    var events: List[GeofenceEvent] = Nil
    override def onGeofence(event: GeofenceEvent): Task[Unit] = Task {
      events = events :+ event
      if (event.place.id == "once") Geofences.remove("once")
    }
  }

  private def named(places: Geofence*): Unit =
    Platform.saveSetting("everyui.geofences.places", places.map(p => GeofencePlace(p).written).mkString("\n"))

  private def clean(): Unit = {
    Geofences.clear()
    Background.forget()
    Heard.events = Nil
  }

  override def afterAll(): Unit = {
    fx(clean())
    super.afterAll()
  }

  "Geofences" should {
    "refuse a place where there are none" in fx {
      clean()
      Geofences.supported shouldBe false
      Geofences.add(shop) shouldBe false
      Geofences.running shouldBe false
      Geofences.all shouldBe Nil
    }

    "tell the app's BackgroundApp of arriving and leaving, and say where the device is" in fx {
      clean()
      Background.start(Heard)
      named(shop)
      Fixes.heard(List(at(4000, 1))).start()
      Fixes.heard(List(at(100, 10))).start()
      Geofences.inside shouldBe List(shop)
      Fixes.heard(List(at(4000, 20))).start()
      Geofences.inside shouldBe Nil
      Heard.events.map(_.getClass.getSimpleName) shouldBe List("PlaceEntered", "PlaceLeft")
    }

    "let the app remove a place as it hears of it, the others kept" in fx {
      clean()
      Background.start(Heard)
      named(shop, shop.copy(id = "once"))
      Fixes.heard(List(at(0, 1))).start()
      Heard.events.size shouldBe 2
      Geofences.all.map(_.id) shouldBe List("shop")
      Geofences.remove("shop")
      Geofences.running shouldBe false
    }

    "keep the places where the location with the app closed is not allowed" in fx {
      clean()
      named(shop)
      Fixes.work().start()
      Geofences.resume()
      Geofences.all shouldBe List(shop)
    }
  }
}
