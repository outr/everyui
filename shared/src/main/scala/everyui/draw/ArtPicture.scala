package everyui.draw

import everyui.spatial.Rect

/** A picture written into an SVG (its `<image>`, a `data:` address of a PNG or a JPEG, or of another kind the platform
  * decodes): drawn over the first `over` of the art's shapes and under the rest, in a box at `x`, `y`, `width` by
  * `height` (0 where the file gives none: the picture's own), in units that `matrix` (SVG's `matrix(a b c d e f)`)
  * takes to what it is drawn in. `align` is how it sits in a box of another shape (`preserveAspectRatio`'s "xMidYMid"
  * and the rest, "none" to be stretched to it), whole within it or, with `slice`, covering it and cut to it. */
case class ArtPicture(data: String, over: Int, x: Double, y: Double, width: Double, height: Double, align: String,
                      slice: Boolean, opacity: Double, matrix: List[Double]) {
  /** Its box, for a picture `wide` by `high` pixels: a side the file leaves out is in the picture's proportion to the
    * one it gives, and both are the picture's own where it gives neither. */
  def box(wide: Double, high: Double): Rect =
    if (wide <= 0.0 || high <= 0.0) Rect(x, y, width, height)
    else if (width > 0.0 && height > 0.0) Rect(x, y, width, height)
    else if (width > 0.0) Rect(x, y, width, width * high / wide)
    else if (height > 0.0) Rect(x, y, height * wide / high, height)
    else Rect(x, y, wide, high)

  /** Where a picture `wide` by `high` pixels is drawn, in its box or, with `slice`, past it. */
  def drawn(wide: Double, high: Double): Rect = {
    val in = box(wide, high)
    if (align == "none" || wide <= 0.0 || high <= 0.0) in
    else {
      val (across, down) = (in.width / wide, in.height / high)
      val scale = if (slice) math.max(across, down) else math.min(across, down)
      val (w, h) = (wide * scale, high * scale)
      Rect(in.x + (in.width - w) * ArtPicture.along(align, "xMin", "xMax"),
        in.y + (in.height - h) * ArtPicture.along(align, "YMin", "YMax"), w, h)
    }
  }
}

object ArtPicture {
  /** How far along the room left over something sits: none of it, all, or half. */
  private[draw] def along(align: String, start: String, end: String): Double =
    if (align.contains(start)) 0.0 else if (align.contains(end)) 1.0 else 0.5

  /** Whether `address` is a picture written into the file: a `data:` address of pixels, not of another SVG. */
  def readable(address: String): Boolean = {
    val head = address.substring(0, math.min(32, address.length)).toLowerCase
    head.startsWith("data:image/") && !head.startsWith("data:image/svg")
  }
}
