package everyui.render

/** How large a moving picture's frames are decoded on Android. Skia, which plays them, decodes a WebP's frames at the
  * size asked for where that is smaller both ways, and a GIF's always at the file's own size, scaling them as they are
  * drawn. Up to four frames are held at once. Plain Scala (MovingSizeSpec). */
object MovingSize {
  /** The most pixels a frame is decoded with: 16 MB at 4 bytes a pixel. */
  val mostPixels: Long = 4L * 1024L * 1024L

  /** How many times larger than it was decoded for a picture is drawn before it is decoded again. */
  private val slack: Double = 1.25

  /** Whether a picture `w` by `h` pixels can be played within `mostPixels`: a GIF only where its own size is. */
  def plays(gif: Boolean, w: Int, h: Int): Boolean = w > 0 && h > 0 && (!gif || w.toLong * h.toLong <= mostPixels)

  /** The size to ask for of a picture `w` by `h` pixels drawn at `wide` by `high` (0 where not known): what it is
    * drawn at, so it is scaled once and smoothly, or its own; smaller still where its frames would be past
    * `mostPixels`. */
  def target(w: Int, h: Int, wide: Int, high: Int): (Int, Int) = {
    val (tw, th) = if (wide > 0 && high > 0) (wide, high) else (w, h)
    val (dw, dh) = if (smaller(w, h, tw, th)) (tw, th) else (w, h)
    if (dw.toLong * dh.toLong <= mostPixels) (tw, th) else within(dw, dh)
  }

  /** `w` by `h` at the same proportions, with no more than `mostPixels`. */
  def within(w: Int, h: Int): (Int, Int) = {
    val pixels = w.toDouble * h.toDouble
    if (pixels <= mostPixels.toDouble) (w, h)
    else {
      val share = math.sqrt(mostPixels.toDouble / pixels)
      (math.max(1, (w * share).toInt), math.max(1, (h * share).toInt))
    }
  }

  /** Whether frames asked for at `tw` by `th` are decoded smaller than the picture's own `w` by `h`. */
  def smaller(w: Int, h: Int, tw: Int, th: Int): Boolean = tw < w && th < h

  /** Whether a view `wide` by `high` pixels shows frames decoded at `tw` by `th` so much larger that they are to be
    * decoded again. */
  def outgrown(tw: Int, th: Int, wide: Int, high: Int): Boolean = wide > tw * slack || high > th * slack
}
