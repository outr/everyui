package everyui.location

/** A place the app wants to hear of the person arriving at or leaving (`Geofences`): its own name for it (`id`), its
  * middle in degrees, and how many metres around it count as there. A phone in a pocket is placed to some tens of
  * metres, so a radius under 100 is entered late or not at all. (0.1.119) */
case class Geofence(id: String, latitude: Double, longitude: Double, radius: Double = 150.0) {
  /** How far `position` is from its middle, metres. */
  def distanceTo(position: Position): Double =
    Position(latitude, longitude, 0.0, None, None, None, position.time).distanceTo(position)

  /** What is wrong with it, said; None where it can be watched. */
  def problem: Option[String] =
    if (id.isEmpty) Some("a place with no id")
    else if (!(radius > 0.0)) Some("the place " + id + " has no radius")
    else if (!(latitude >= -90.0 && latitude <= 90.0 && longitude >= -180.0 && longitude <= 180.0))
      Some("the place " + id + " is nowhere on the earth")
    else None
}
