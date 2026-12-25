package everyui.location

/** What Android's visits know, and what they wait for next, decided from given times (milliseconds since 1970) and
  * positions alone: the stay so far (`dwell`), whether the device moves (`motion`: None where no sensor is heard, which
  * is the case but for EveryUI's service), whether it has a sensor that tells of stopping (`stills`), when a position
  * was last asked for or heard (`tried`), how many times in a row none came (`misses`), how many fixes in a row found
  * the device still at the place it moved about in (`checks`), and when the last position heard was fixed (`heard`, -1
  * for never).
  *
  * With no sensors and no `fine` it asks for nothing, and the visits go by the fix every 15 minutes and the one as a
  * stay begun would be long enough. With sensors, no position is fixed while the device lies still at a place it has
  * arrived at; moving there, it is looked for after two minutes and then less and less often until it has left or been
  * still a while; and stopping anywhere has a position fixed a minute later, the stay taken to begin as it stopped. */
case class VisitTracker(dwell: Option[Dwell] = None, motion: Option[Stirring] = None, stills: Boolean = false,
                        tried: Long = 0L, misses: Int = 0, checks: Int = 0, heard: Long = -1L) {
  import Stirring.*
  import VisitTracker.*

  private def arrived: Boolean = dwell.exists(_.arrived)

  /** `position` judged (`Dwell.heard`), and what it makes of the visit; one no newer than the last changes nothing. A
    * stay begun while the device lay still began as it came to rest. */
  def hears(options: VisitOptions, position: Position): (VisitTracker, List[VisitEvent]) =
    if (position.time <= heard) (this, Nil)
    else {
      val (after, events) = Dwell.heard(options, dwell, position)
      val begun = after.exists(d => !dwell.exists(_.since == d.since))
      val placed = motion match {
        case Some(AtRest(since)) if begun && since > heard && since < position.time => after.map(_.copy(since = since))
        case _ => after
      }
      val counted = arrived && !begun && placed.nonEmpty && !settled && motion.nonEmpty
      (copy(dwell = placed, tried = math.max(tried, position.time), misses = 0, checks = if (counted) checks + 1
        else if (begun || placed.isEmpty) 0 else checks, heard = position.time), events)
    }

  /** A position asked for at `now`: missed until one is heard. */
  def tries(now: Long): VisitTracker = copy(tried = now, misses = misses + 1)

  /** The sensors heard from `now` on, with one that tells of stopping or not (`stills`), or no longer (None). */
  def senses(stills: Option[Boolean], now: Long): VisitTracker = stills match {
    case None => copy(motion = None, stills = false)
    case Some(s) => copy(motion = motion.orElse(Some(AtRest(now))), stills = s)
  }

  /** The motion sensor fired. A device at rest since a position was fixed was at that place until now. */
  def moved(options: VisitOptions, now: Long): (VisitTracker, List[VisitEvent]) = motion match {
    case Some(AtRest(since)) =>
      val (stayed, events) = dwell.filter(_.last >= since) match {
        case Some(d) =>
          val (after, said) = d.stayed(options, now)
          (Some(after), said)
        case None => (dwell, Nil)
      }
      (copy(dwell = stayed, motion = Some(Stirred(now, now)), checks = if (now - since >= calm) 0 else checks), events)
    case Some(moving) => (copy(motion = Some(Stirred(now, moving.from))), Nil)
    case None => (this, Nil)
  }

  /** The stationary sensor fired. */
  def stilled(now: Long): VisitTracker = motion match {
    case Some(AtRest(_)) | None => this
    case Some(_) => copy(motion = Some(AtRest(now)))
  }

  /** The time asked for (`wake`) has come: the motion sensor asked again, or, having said nothing since it was, the
    * device taken to be at rest. */
  def woke(now: Long): VisitTracker = motion match {
    case Some(Stirred(since, from)) if !stills && now >= since + minute => copy(motion = Some(Harkening(now, from)))
    case Some(Harkening(since, _)) if now >= since + least => copy(motion = Some(AtRest(since)))
    case _ => this
  }

  /** The motion sensor wanted. */
  def wantsMotion: Boolean = motion.exists {
    case Stirred(_, _) => false
    case _ => true
  }

  /** The stationary sensor wanted. */
  def wantsStill: Boolean = stills && motion.exists {
    case Stirred(_, _) => true
    case _ => false
  }

  /** When a position is next to be fixed, beside the work every 15 minutes; None where that is enough. */
  def due(options: VisitOptions): Option[Long] = {
    val again = tried + gap(misses)
    val there = tried + gap(math.max(checks, misses))
    // a stay begun, looked at again once it would be long enough
    val check = dwell.filter(d => !d.arrived && (motion.nonEmpty || options.fine))
      .map(d => math.max(d.since + options.minMinutes.toLong * minute + minute / 2L, again))
    val next = motion match {
      case Some(AtRest(since)) =>
        if (settled) None else Some(math.max(since + minute, if (arrived) there else again))
      case Some(moving) if arrived => Some(math.max(moving.from + least, there))
      case _ => if (options.fine && !arrived) Some(again) else None
    }
    VisitTracker.sooner(check, next)
  }

  /** When to be woken: a position due, or the motion sensor to be asked again or believed (`woke`). */
  def wake(options: VisitOptions): Option[Long] = VisitTracker.sooner(due(options), motion match {
    case Some(Stirred(since, _)) if !stills => Some(since + minute)
    case Some(Harkening(since, _)) => Some(since + least)
    case _ => None
  })

  /** At rest, with a position fixed since it was. */
  private def settled: Boolean = motion match {
    case Some(AtRest(since)) => misses == 0 && tried >= since + minute
    case _ => false
  }

  /** Lying still at a place arrived at, a motion sensor watching: no position is needed. Two hours after the last one
    * it is asked for all the same, so a sensor that missed the device leaving does not keep it there for good. */
  def resting(now: Long): Boolean = arrived && settled && now - tried < trust

  /** Whether the work every 15 minutes is to fix a position: always, but where the device is known to lie still, or
    * the tracker has had one fixed by itself (`due`) a little before. */
  def needs(options: VisitOptions, now: Long): Boolean =
    !resting(now) && !((motion.nonEmpty || options.fine) && now - tried < 10L * minute)

  /** As kept in the app's settings: not the dwell, which has its own, nor the motion, which a process ends with. */
  def written: String = List(tried.toString, misses.toString, checks.toString, heard.toString).mkString(",")
}

object VisitTracker {
  private val minute = 60000L
  /** The least time from a fix, or from the device moving off, to the next. */
  private val least = 2L * minute
  /** Rest enough to be watched closely again as it ends. */
  private val calm = 10L * minute
  /** How long a motion sensor's silence is believed. */
  private val trust = 120L * minute

  /** The time to the next fix after `n` in a row that said nothing new: 2 minutes, 4, 8, then 15. */
  private[location] def gap(n: Int): Long =
    if (n <= 0) least else if (n == 1) 2L * least else if (n == 2) 4L * least else 15L * minute

  private[location] def sooner(a: Option[Long], b: Option[Long]): Option[Long] = (a, b) match {
    case (Some(x), Some(y)) => Some(math.min(x, y))
    case (Some(_), None) => a
    case _ => b
  }

  /** A tracker as `written` kept it, or one that has heard nothing. */
  def read(text: String): VisitTracker = {
    val parts = text.split(',')
    if (parts.length != 4) VisitTracker()
    else try VisitTracker(tried = parts(0).toLong, misses = parts(1).toInt, checks = parts(2).toInt,
      heard = parts(3).toLong)
    catch { case _: NumberFormatException => VisitTracker() }
  }
}
