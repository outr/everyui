package everyui.qt

/** Pictures of what raster and the quick renderer draw held to each other (QtQuickParitySpec, QtWindowInputSpec): a
  * pixel matches where its channels are each within `close` levels of raster's; one that does not is let pass only as
  * anti-aliasing, its colour within the range raster draws round it (its pixel and the eight about it) by `slack`, as an
  * edge a fraction of a pixel along would be. Pixels are ARGB, a row after another, with their width and height. */
object QtPixels {
  /** Where `quick` differs from `raster` past anti-aliasing: each such pixel, at most `limit` of them described. */
  def unlike(raster: (Array[Int], Int, Int), quick: (Array[Int], Int, Int), limit: Int = 8, close: Int = 10,
             slack: Int = 12): List[String] = {
    val (r, w, h) = raster
    val (q, qw, qh) = quick
    if (w != qw || h != qh) return List(s"raster drew ${w}x$h, quick ${qw}x$qh")
    def channel(p: Int, c: Int): Int = (p >> (c * 8)) & 0xff
    val found = List.newBuilder[String]
    var count = 0
    for (y <- 0 until h; x <- 0 until w) {
      val rp = r(y * w + x)
      val qp = q(y * w + x)
      val near = (0 until 4).forall(c => math.abs(channel(rp, c) - channel(qp, c)) <= close)
      if (!near) {
        val edge = (0 until 4).forall { c =>
          var lo = 255
          var hi = 0
          for (dy <- -1 to 1; dx <- -1 to 1) {
            val nx = math.min(w - 1, math.max(0, x + dx))
            val ny = math.min(h - 1, math.max(0, y + dy))
            val v = channel(r(ny * w + nx), c)
            lo = math.min(lo, v)
            hi = math.max(hi, v)
          }
          val v = channel(qp, c)
          v >= lo - slack && v <= hi + slack
        }
        if (!edge) {
          count += 1
          if (count <= limit) found += f"($x%d, $y%d): raster #${rp & 0xffffffffL}%08x, quick #${qp & 0xffffffffL}%08x"
        }
      }
    }
    val listed = found.result()
    if (count > limit) listed :+ s"and ${count - limit} more" else listed
  }
}
