package everyui.location

/** The places watched for the app (`Geofences`), and what they wait for next, decided from given times (milliseconds
  * since 1970) and positions alone: where the device was last heard to be (`at`), whether it had moved since the time
  * before (`moving`), when a position was last asked for or heard (`tried`), and how many times in a row none came
  * (`misses`).
  *
  * A position is due as soon as the device could have reached the edge of the nearest place, at 50 metres a second: no
  * sooner than 3 minutes after the last while it moves and 15 while it does not, and two hours after it at the
  * latest. So a place far away costs next to nothing, and one near by no more than the visits do until the device
  * moves. */
case class GeofenceWatch(places: List[GeofencePlace] = Nil, at: Option[Position] = None, moving: Boolean = false,
                         tried: Long = 0L, misses: Int = 0) {
  import GeofenceWatch.*

  /** `position` judged for each place; one no newer than the last changes nothing. */
  def hears(position: Position): (GeofenceWatch, List[GeofenceEvent]) =
    if (places.isEmpty || at.exists(_.time >= position.time)) (this, Nil)
    else {
      val judged = places.map(_.hears(position))
      val moved = at.exists(p => p.distanceTo(position) > math.max(50.0, p.accuracy + position.accuracy))
      (GeofenceWatch(judged.map(_._1), Some(position), moved, math.max(tried, position.time)), judged.flatMap(_._2))
    }

  /** A position asked for at `now`: missed until one is heard. */
  def tries(now: Long): GeofenceWatch = copy(tried = now, misses = misses + 1)

  /** `fence` watched too, in place of the one with its id: whether the device is there is found out at once, unless it
    * is the same place. */
  def adding(fence: Geofence): GeofenceWatch =
    if (places.exists(_.fence == fence)) this
    else GeofenceWatch(places.filter(_.fence.id != fence.id) :+ GeofencePlace(fence))

  /** The place `id` watched no longer. */
  def removing(id: String): GeofenceWatch = copy(places = places.filter(_.fence.id != id))

  /** When a position is next to be fixed: None with no place, or where the device is known to lie still (`resting`,
    * the visits' motion sensor watching) since the last was heard. */
  def due(resting: Boolean): Option[Long] = at match {
    case _ if places.isEmpty => None
    case None => Some(tried + VisitTracker.gap(misses))
    case Some(_) if resting => None
    case Some(p) =>
      val edge = places.map(place => math.abs(place.fence.distanceTo(p) - place.fence.radius)).foldLeft(furthest)(math.min)
      Some(tried + math.max(if (moving) 3L * minute else usual, (edge / fastest * 1000.0).toLong))
  }

  /** When to be woken for one: None where the work every 15 minutes is soon enough. */
  def wake(resting: Boolean): Option[Long] = due(resting).filter(_ < tried + usual)

  /** Whether the work every 15 minutes is to fix a position: one due by now, or before the work would run again. */
  def needs(resting: Boolean, now: Long): Boolean = due(resting).exists(_ <= now + 5L * minute)

  /** As kept in the app's settings: all but the places, which have their own. */
  def written: String = {
    val seen = at.map(p => List(p.latitude, p.longitude, p.accuracy).map(_.toString) :+ p.time.toString).getOrElse(Nil)
    (List(tried.toString, misses.toString, if (moving) "1" else "0") ++ seen).mkString(",")
  }
}

object GeofenceWatch {
  private val minute = 60000L
  /** The work's own pace. */
  private val usual = 15L * minute
  /** Metres a second: 180 km/h. */
  private val fastest = 50.0
  /** As far as a distance matters: two hours at `fastest`. */
  private val furthest = fastest * 7200.0

  /** The watch as `written` kept it, over `places`. */
  def read(text: String, places: List[GeofencePlace]): GeofenceWatch = {
    val parts = text.split(',')
    if (parts.length != 3 && parts.length != 7) GeofenceWatch(places)
    else try {
      val at =
        if (parts.length != 7) None
        else Some(Position(parts(3).toDouble, parts(4).toDouble, parts(5).toDouble, None, None, None, parts(6).toLong))
      GeofenceWatch(places, at, parts(2) == "1", parts(0).toLong, parts(1).toInt)
    }
    catch { case _: NumberFormatException => GeofenceWatch(places) }
  }
}
