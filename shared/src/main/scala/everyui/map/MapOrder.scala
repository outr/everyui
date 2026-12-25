package everyui.map

/** The order the keys go through what is on a map (`MapView.order`): as the app gave the markers and then the shapes
  * (`AsGiven`, the default); by place, as a page is read, from the top down in rows and across each (`ByPlace`); or by
  * the app's own list of keys (`ByKey`), whatever is not in it after what is, as given. A cluster comes where the first
  * of its markers would.
  *
  * {{{
  *   map.order @= MapOrder.ByPlace
  *   map.order @= MapOrder.ByKey(stops.map(_.id))      // a route's stops, in the order they are called at
  * }}} */
sealed trait MapOrder

object MapOrder {
  case object AsGiven extends MapOrder
  case object ByPlace extends MapOrder
  case class ByKey(keys: Vector[String]) extends MapOrder

  // how tall a row is that what lies in it is read across, in pixels
  private val row = 64.0

  /** `stops`, in the order given, in `order`, on a map where a unit of the world is `scale` pixels. */
  private[map] def sorted(stops: Vector[MapStop], order: MapOrder, scale: Double): Vector[MapStop] = order match {
    case AsGiven => stops
    // across first and then by rows, each sort keeping what it finds equal as it was
    case ByPlace =>
      val across = by(stops, stops.map(_.box.centerX))
      by(across, across.map(s => math.floor(s.box.centerY * scale / row)))
    case ByKey(keys) =>
      var places: Map[String, Double] = Map.empty
      var i = 0
      keys.foreach { k =>
        if (!places.contains(k)) places = places + (k -> i.toDouble)
        i += 1
      }
      val last = keys.length.toDouble
      by(stops, stops.map(s => s.keys.foldLeft(last)((least, k) => math.min(least, places.getOrElse(k, last)))))
  }

  /** `stops` with the least of `ranks` first, those of the same rank as they were: merged by halves, as a map may have
    * thousands. */
  private def by(stops: Vector[MapStop], ranks: Vector[Double]): Vector[MapStop] = {
    val n = stops.length
    val rank = new Array[Double](n)
    var from = new Array[Int](n)
    var to = new Array[Int](n)
    var i = 0
    while (i < n) {
      rank(i) = ranks(i)
      from(i) = i
      i += 1
    }
    var run = 1
    while (run < n) {
      var start = 0
      while (start < n) {
        val middle = math.min(n, start + run)
        val end = math.min(n, start + run * 2)
        var a = start
        var b = middle
        var at = start
        while (at < end) {
          if (a < middle && (b >= end || rank(from(a)) <= rank(from(b)))) {
            to(at) = from(a)
            a += 1
          }
          else {
            to(at) = from(b)
            b += 1
          }
          at += 1
        }
        start = end
      }
      val merged = to
      to = from
      from = merged
      run = run * 2
    }
    var out: Vector[MapStop] = Vector.empty
    i = 0
    while (i < n) {
      out = out :+ stops(from(i))
      i += 1
    }
    out
  }
}
