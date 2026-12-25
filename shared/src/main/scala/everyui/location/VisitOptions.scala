package everyui.location

import everyui.net

/** What makes a visit (`Visits.start`): the device kept within `radius` metres of one place for at least `minMinutes`.
  * Apple's visits (CLVisit) are the system's own judgement and use none of these.
  *
  * `fine` is for an app to which short stops are worth the battery: on Android, a position is fixed about every two
  * minutes for as long as the device is not staying anywhere, rather than every 15 (Android may stretch it: see
  * `Visits`). `notice` is for one that wants the motion sensors heard with the app closed: Android then runs EveryUI's
  * foreground service, which shows it, where the build declares the service (`LocationUse(sensors = true)`) and the
  * device has the sensors; without either the visits go on as if it were None. (Both 0.1.119) */
case class VisitOptions(minMinutes: Int = 10, radius: Double = 100.0, fine: Boolean = false,
                        notice: Option[VisitNotice] = None) {
  /** As kept in the app's settings: the last field, always there, keeps an empty one before it from being dropped. */
  def written: String = {
    val stay = minMinutes.toString + "," + radius.toString
    val finer = if (fine) "1" else "0"
    notice match {
      case Some(n) => List(stay, finer, net.encode(n.title), net.encode(n.body), net.encode(n.channel),
        net.encode(n.path), "n").mkString(",")
      case None => if (fine) stay + "," + finer else stay
    }
  }
}

object VisitOptions {
  /** Options as `written` kept them (before 0.1.119 too, the first two alone), or None. */
  def read(text: String): Option[VisitOptions] = {
    val parts = text.split(',')
    if (parts.length != 2 && parts.length != 3 && parts.length != 8) None
    else try {
      val notice =
        if (parts.length != 8) None
        else Some(VisitNotice(net.decode(parts(3)), net.decode(parts(4)), net.decode(parts(5)), net.decode(parts(6))))
      Some(VisitOptions(parts(0).toInt, parts(1).toDouble, parts.length > 2 && parts(2) == "1", notice))
    }
    catch { case _: NumberFormatException => None }
  }
}
