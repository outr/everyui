package everyui.location

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What Android's visits wait for next (`VisitTracker`), from given times, positions and what the motion sensors say: as
  * before with no sensors, finer fixes on the way where the app asks, and with the sensors a fix as the device stops, as
  * it moves off, and none while it lies still. */
class VisitTrackerSpec extends AnyWordSpec with Matchers {
  import Stirring.*

  private val options = VisitOptions(minMinutes = 5, radius = 100.0)
  private val fine = options.copy(fine = true)
  private val minute = 60000L
  /** Late in a day, so that a tracker which has tried nothing has something due. */
  private val start = 1000L * minute
  private def time(minutes: Double): Long = start + (minutes * minute).toLong
  private def at(metres: Double, minutes: Double, accuracy: Double = 20.0): Position =
    Position(51.5 + metres / 111195.0, -0.12, accuracy, None, None, None, time(minutes))

  private def names(events: List[VisitEvent]): List[String] = events.map(_.getClass.getSimpleName)

  /** Arrived at a place and lying still there since minute 0, its last fix at minute 6. */
  private def settled(stills: Boolean = true): VisitTracker = {
    val still = VisitTracker().senses(Some(stills), time(0))
    val (first, _) = still.hears(options, at(0, 1))
    val (arrived, events) = first.hears(options, at(5, 6))
    names(events) shouldBe List("Arrived")
    arrived
  }

  "Visits with no sensors" should {
    "wait for nothing but the work every 15 minutes, which always fixes a position" in {
      val (one, _) = VisitTracker().hears(options, at(0, 0))
      one.due(options) shouldBe None
      one.wake(options) shouldBe None
      one.needs(options, time(1)) shouldBe true
      val (two, events) = one.hears(options, at(5, 6))
      names(events) shouldBe List("Arrived")
      two.wake(options) shouldBe None
      two.needs(options, time(7)) shouldBe true
      two.resting(time(7)) shouldBe false
      // no sensor to say so
      two.moved(options, time(8)) shouldBe ((two, Nil))
      two.stilled(time(8)) shouldBe two
    }

    "fix a position every two minutes on the way where the app asks for it, and no more once arrived" in {
      val (one, _) = VisitTracker().hears(fine, at(0, 0))
      one.due(fine) shouldBe Some(time(2))
      val (two, _) = one.hears(fine, at(3000, 2))
      two.due(fine) shouldBe Some(time(4))
      two.needs(fine, time(5)) shouldBe false
      val (three, _) = two.hears(fine, at(3010, 5))
      val (four, events) = three.hears(fine, at(3005, 7.5))
      names(events) shouldBe List("Arrived")
      four.due(fine) shouldBe None
    }

    "ask less and less often where no position comes" in {
      val gaps = (1 to 5).scanLeft(VisitTracker(tried = time(0)))((t, _) => t.tries(time(0)))
        .map(t => (t.due(fine).get - time(0)) / minute)
      gaps shouldBe Vector(2, 4, 8, 15, 15, 15)
    }
  }

  "Visits with the motion sensors" should {
    "fix nothing while the device lies still at a place, for two hours at a time" in {
      val still = settled()
      still.wantsMotion shouldBe true
      still.wantsStill shouldBe false
      still.wake(options) shouldBe None
      still.resting(time(30)) shouldBe true
      still.needs(options, time(100)) shouldBe false
      still.needs(options, time(127)) shouldBe true
    }

    "look for the device as it moves off, and tell it was there until then" in {
      val (moving, said) = settled().moved(options, time(90))
      said shouldBe Nil
      moving.wantsMotion shouldBe false
      moving.wantsStill shouldBe true
      moving.due(options) shouldBe Some(time(92))
      val (gone, events) = moving.hears(options, at(900, 92))
      names(events) shouldBe List("Departed")
      events.head.visit.departed shouldBe Some(time(90))
      gone.dwell.get.since shouldBe time(92)
    }

    "look less and less often for one that moves about where it is, until it has lain still a while" in {
      var tracker = settled().moved(options, time(30))._1
      var now = 30.0
      val gaps = (1 to 4).toList.map { _ =>
        val next = (tracker.due(options).get - start).toDouble / minute
        val gap = next - now
        now = next
        tracker = tracker.tries(time(now)).hears(options, at(3, now))._1
        gap
      }
      gaps shouldBe List(2.0, 4.0, 8.0, 15.0)
      // still for a moment: a fix is due no sooner than it was
      tracker.stilled(time(now + 1)).due(options) shouldBe Some(time(now + 15))
      // still for ten minutes, then moving again
      val calm = tracker.stilled(time(now + 1)).hears(options, at(3, now + 15))._1
      calm.moved(options, time(now + 20))._1.due(options) shouldBe Some(time(now + 22))
    }

    "fix a position a minute after the device stops, and take the stay to have begun then" in {
      val driving = settled().moved(options, time(60))._1.hears(options, at(2000, 62))._1
        .hears(options, at(8000, 78))._1
      val stopped = driving.stilled(time(80))
      stopped.due(options) shouldBe Some(time(81))
      val (there, _) = stopped.tries(time(81)).hears(options, at(9000, 81))
      there.dwell.get.since shouldBe time(80)
      // looked at again as it would be long enough, and no sooner
      there.due(options) shouldBe Some(time(85.5))
      val (arrived, events) = there.hears(options, at(9010, 85.5))
      names(events) shouldBe List("Arrived")
      events.head.visit.arrived shouldBe time(80)
      arrived.wake(options) shouldBe None
    }

    "tell a stop that ended before the next fix, from the device having lain still until it moved" in {
      val stopped = settled().moved(options, time(60))._1.hears(options, at(2000, 62))._1.stilled(time(80))
      val there = stopped.tries(time(81)).hears(options, at(9000, 81))._1
      val (moving, events) = there.moved(options, time(85.2))
      names(events) shouldBe List("Arrived")
      val (_, gone) = moving.hears(options, at(9900, 87.2))
      names(gone) shouldBe List("Departed")
      gone.head.visit.departed shouldBe Some(time(85.2))
    }

    "ask nothing at a stop shorter than a minute" in {
      val driving = settled().moved(options, time(60))._1.hears(options, at(2000, 62))._1
      val before = driving.due(options)
      driving.stilled(time(63)).moved(options, time(63.5))._1.due(options) shouldBe before
    }

    "find out by the motion sensor alone that the device has stopped, where no other tells" in {
      val moving = settled(stills = false).moved(options, time(60))._1
      moving.wantsMotion shouldBe false
      moving.wantsStill shouldBe false
      moving.woke(time(60.5)) shouldBe moving
      val asked = moving.woke(time(61))
      asked.motion shouldBe Some(Harkening(time(61), time(60)))
      asked.wantsMotion shouldBe true
      // still moving: from when it moved off is kept
      asked.moved(options, time(61.2))._1.motion shouldBe Some(Stirred(time(61.2), time(60)))
      asked.wake(options) shouldBe Some(time(62))
      val rested = asked.woke(time(63))
      rested.motion shouldBe Some(AtRest(time(61)))
      rested.due(options) shouldBe Some(time(62))
    }

    "go on as without them once they are no longer heard" in {
      val lost = settled().senses(None, time(40))
      lost.motion shouldBe None
      lost.wake(options) shouldBe None
      lost.needs(options, time(41)) shouldBe true
    }
  }

  "A tracker" should {
    "pass over a position no newer than the last" in {
      val (one, _) = VisitTracker().hears(options, at(0, 5))
      one.hears(options, at(900, 5)) shouldBe ((one, Nil))
    }

    "be kept in the settings and read back, but for the stay and the motion" in {
      val kept = settled().tries(time(9))
      VisitTracker.read(kept.written) shouldBe kept.copy(dwell = None, motion = None, stills = false)
      VisitTracker.read("") shouldBe VisitTracker()
      VisitTracker.read("1,x,3,4") shouldBe VisitTracker()
    }
  }
}
