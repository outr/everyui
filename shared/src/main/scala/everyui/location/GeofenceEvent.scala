package everyui.location

/** What `Geofences` tells the app's `BackgroundApp.onGeofence`: the person has arrived at a place it named, or has left
  * one they were at, and the position that said so (its `time` when). (0.1.119) */
sealed trait GeofenceEvent {
  def place: Geofence
  def position: Position
}

object GeofenceEvent {
  /** There now; also where they were there already as the place was named. */
  case class PlaceEntered(place: Geofence, position: Position) extends GeofenceEvent
  /** No longer there. */
  case class PlaceLeft(place: Geofence, position: Position) extends GeofenceEvent
}
