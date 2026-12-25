package everyui.location

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The places an app names (`GeofenceWatch`, `GeofencePlace`), from given times and positions: arriving and leaving,
  * nothing at the edge, how soon the next position is wanted, and how they are kept in the settings. */
class GeofenceWatchSpec extends AnyWordSpec with Matchers {
  private val minute = 60000L
  private val shop = Geofence("shop:42", 51.5, -0.12, 200.0)
  /** `metres` north of the shop, fixed at `minutes`. */
  private def at(metres: Double, minutes: Long, accuracy: Double = 20.0): Position =
    Position(51.5 + metres / 111195.0, -0.12, accuracy, None, None, None, minutes * minute)

  private def fed(watch: GeofenceWatch, positions: Position*): (GeofenceWatch, List[GeofenceEvent]) =
    positions.foldLeft((watch, List.empty[GeofenceEvent])) { case ((w, said), p) =>
      val (after, events) = w.hears(p)
      (after, said ++ events)
    }

  private def names(events: List[GeofenceEvent]): List[String] = events.map(_.getClass.getSimpleName)

  private val watched = GeofenceWatch().adding(shop)

  "A place" should {
    "be entered and left once each, and nothing told of a device that starts away from it" in {
      val (_, events) = fed(watched, at(5000, 1), at(100, 10), at(50, 20), at(3000, 30), at(4000, 40))
      names(events) shouldBe List("PlaceEntered", "PlaceLeft")
      events.map(_.position.time) shouldBe List(10 * minute, 30 * minute)
      events.head.place shouldBe shop
    }

    "be entered where the device is there as it is named" in {
      names(fed(watched, at(10, 1))._2) shouldBe List("PlaceEntered")
    }

    "not come and go with a device at its edge" in {
      names(fed(watched, at(190, 1), at(215, 2), at(195, 3), at(240, 4), at(199, 5))._2) shouldBe List("PlaceEntered")
      names(fed(watched, at(1000, 1), at(220, 2), at(205, 3))._2) shouldBe Nil
    }

    "neither be entered nor left by a position too rough to tell" in {
      names(fed(watched, at(1000, 1), at(50, 2, accuracy = 900.0))._2) shouldBe Nil
      names(fed(watched, at(10, 1), at(900, 2, accuracy = 800.0))._2) shouldBe List("PlaceEntered")
      names(fed(watched, at(10, 1), at(5000, 2, accuracy = 800.0))._2) shouldBe List("PlaceEntered", "PlaceLeft")
    }

    "say what is wrong with it" in {
      shop.problem shouldBe None
      shop.copy(id = "").problem should not be None
      shop.copy(radius = 0.0).problem should not be None
      shop.copy(latitude = 91.0).problem should not be None
      shop.copy(longitude = Double.NaN).problem should not be None
    }
  }

  "The watch" should {
    "want nothing with no place, and a position soon after one is named" in {
      GeofenceWatch().due(resting = false) shouldBe None
      watched.due(resting = true) shouldBe Some(2 * minute)
      watched.tries(10 * minute).due(resting = false) shouldBe Some(14 * minute)
    }

    "want the next as the device could be at the nearest place, two hours on at the latest" in {
      val far = fed(watched, at(90200, 1))._1
      // 90 km at 50 metres a second is half an hour
      far.due(resting = false).get.toDouble shouldBe (31.0 * minute) +- 1000.0
      far.wake(resting = false) shouldBe None
      far.needs(resting = false, 16 * minute) shouldBe false
      far.needs(resting = false, 30 * minute) shouldBe true
      fed(watched, at(2000000, 1))._1.due(resting = false) shouldBe Some(121 * minute)
    }

    "look closely only at a device that moves near by" in {
      val here = fed(watched, at(1200, 1))._1
      here.due(resting = false) shouldBe Some(16 * minute)
      here.wake(resting = false) shouldBe None
      here.needs(resting = false, 15 * minute) shouldBe true
      val walking = fed(here, at(900, 5))._1
      walking.moving shouldBe true
      walking.wake(resting = false) shouldBe Some(8 * minute)
      fed(walking, at(905, 8))._1.moving shouldBe false
    }

    "want nothing while the device is known to lie still" in {
      fed(watched, at(1200, 1))._1.due(resting = true) shouldBe None
    }

    "go by the nearest of several, each told of on its own" in {
      val home = Geofence("home", 51.5 + 3000 / 111195.0, -0.12)
      val both = watched.adding(home)
      both.places.map(_.fence.id) shouldBe List("shop:42", "home")
      names(fed(both, at(0, 1), at(3000, 10))._2) shouldBe List("PlaceEntered", "PlaceLeft", "PlaceEntered")
    }

    "put a place named again in place of the one with its id, and leave the same one as it was" in {
      val (inside, _) = fed(watched, at(0, 1))
      inside.adding(shop) shouldBe inside
      val moved = inside.adding(shop.copy(radius = 300.0))
      moved.places shouldBe List(GeofencePlace(shop.copy(radius = 300.0)))
      moved.at shouldBe None
      moved.removing("shop:42").places shouldBe Nil
    }

    "be kept in the settings and read back as it was" in {
      val odd = Geofence("a,b\nc", 1.5, 2.5, 100.0)
      GeofencePlace.read(GeofencePlace(odd, Some(true)).written) shouldBe Some(GeofencePlace(odd, Some(true)))
      GeofencePlace.read("a,b") shouldBe None
      val watch = fed(watched, at(1200, 1), at(900, 5))._1
      GeofenceWatch.read(watch.written, watch.places) shouldBe watch
      GeofenceWatch.read(watched.written, watched.places) shouldBe watched
      GeofenceWatch.read("", watched.places) shouldBe watched
    }
  }
}
