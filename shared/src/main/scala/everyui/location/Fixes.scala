package everyui.location

import everyui.Permission
import everyui.async.Task
import everyui.background.WorkResult
import everyui.render.{LocationAccess, Platform}

/** The positions Android's visits and places (`Visits`, `Geofences`) go by, one fix serving both: those heard, those
  * fixed in the work every 15 minutes and those fixed as either has one due, and what the platform is to wake them for
  * next. What each makes of a position and when it wants another is its own (`VisitTracker`, `GeofenceWatch`). */
private[everyui] object Fixes {
  private def now: Long = System.currentTimeMillis()

  /** Positions fixed, judged one after another, and what they make of the visits and the places told to the app. */
  def heard(positions: List[Position]): Task[Unit] = judged(positions, positions)

  /** `positions` judged for the visits, and `recent` for the places: what is told of a place is told as happening now,
    * which an old position does not say. */
  private def judged(positions: List[Position], recent: List[Position]): Task[Unit] = {
    val visits = Visits.judged(positions.sortBy(_.time))
    val places = Geofences.judged(recent.sortBy(_.time))
    plan()
    Visits.told(visits).flatMap(_ => Geofences.told(places))
  }

  /** The visits' work, every 15 minutes and once a stay begun would be long enough: a position, where either needs
    * one. */
  def work(): Task[WorkResult] = allowed {
    val time = now
    if (Visits.needs(time) || Geofences.watch.needs(Visits.resting(time), time)) fix(30.0)
    else {
      plan()
      Task.unit
    }
  }.map(_ => WorkResult.Done)

  /** The time `plan` asked to be woken at has come: a position fixed, where one is due. */
  def woke(): Task[Unit] = allowed {
    val time = now
    Visits.woke(time)
    if (Visits.due.exists(_ <= time) || Geofences.watch.due(Visits.resting(time)).exists(_ <= time)) fix(20.0)
    else {
      plan()
      Task.unit
    }
  }

  /** `f` where anything is watched and the location with the app closed is allowed; where it has been taken back, the
    * visits stop and the places wait, quietly. */
  private def allowed(f: => Task[Unit]): Task[Unit] =
    if (!Visits.running && !Geofences.running) Task.unit
    else Location.backgroundPermission.flatMap {
      case Permission.Granted => f
      case _ => Task {
        if (Visits.running) Visits.ended()
        if (Geofences.running) Geofences.pause()
      }
    }

  /** The last position the device knows and a fresh one, judged. */
  private def fix(timeout: Double): Task[Unit] = {
    val time = now
    Visits.tries(time)
    Geofences.tries(time)
    // and another asked for, should this one never be answered
    plan()
    Location.lastKnown().flatMap { last =>
      Location.current(precise = false, timeout = timeout).flatMap { answer =>
        val fresh = answer match {
          case LocationAnswer.Located(p) => List(p)
          case other =>
            Platform.log("visits: no fresh position (" + other.toString + ")")
            Nil
        }
        val positions = last.toList ++ fresh
        judged(positions, positions.filter(_.time >= time - 300000L))
      }
    }
  }

  /** What is waited for next, asked of the platform: the sensors the visits want, and the one time either is to be
    * woken at. */
  def plan(): Unit = if (Visits.supported || Geofences.supported) {
    Visits.arm()
    LocationAccess.fixesWake(VisitTracker.sooner(Visits.wake, Geofences.watch.wake(Visits.resting(now))))
  }
}
