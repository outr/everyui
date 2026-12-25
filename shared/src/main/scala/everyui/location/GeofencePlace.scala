package everyui.location

import everyui.net

/** A place watched (`GeofenceWatch`), and whether the device is there: None until a position says. */
case class GeofencePlace(fence: Geofence, inside: Option[Boolean] = None) {
  /** The place after `position`, and what is told of it. Arriving takes a position within the radius, and one not
    * rougher than twice it; leaving takes one beyond it by 50 metres, or by the position's own accuracy where that is
    * more: between the two nothing changes, so a phone lying at the edge does not come and go. */
  def hears(position: Position): (GeofencePlace, List[GeofenceEvent]) = {
    val distance = fence.distanceTo(position)
    if (distance <= fence.radius && position.accuracy <= fence.radius * 2.0)
      (copy(inside = Some(true)),
        if (inside.contains(true)) Nil else List(GeofenceEvent.PlaceEntered(fence, position)))
    else if (distance > fence.radius + math.max(50.0, position.accuracy))
      (copy(inside = Some(false)),
        if (inside.contains(true)) List(GeofenceEvent.PlaceLeft(fence, position)) else Nil)
    else (this, Nil)
  }

  /** As kept in the app's settings. */
  def written: String = List(net.encode(fence.id), fence.latitude.toString, fence.longitude.toString,
    fence.radius.toString, inside match {
      case Some(true) => "in"
      case Some(false) => "out"
      case None => "unknown"
    }).mkString(",")
}

object GeofencePlace {
  /** A place as `written` kept it, or None. */
  def read(text: String): Option[GeofencePlace] = {
    val parts = text.split(',')
    if (parts.length != 5) None
    else try Some(GeofencePlace(Geofence(net.decode(parts(0)), parts(1).toDouble, parts(2).toDouble, parts(3).toDouble),
      if (parts(4) == "in") Some(true) else if (parts(4) == "out") Some(false) else None))
    catch { case _: NumberFormatException => None }
  }
}
