package everyui.render

/** How much smaller than its own size a picture is decoded on Android (BitmapFactory's `inSampleSize`, a power of
  * two), so a photo far larger than the screen never costs its whole size in memory: a 12000 by 8000 photo is 384 MB
  * decoded whole, an OutOfMemoryError on a phone, or past the 100 MB Canvas refuses to draw. Plain Scala, checked on the
  * desktop (PictureSampleSpec). */
object PictureSample {
  /** The most pixels a picture is decoded with: 64 MB at 4 bytes a pixel, well under what Canvas refuses to draw. */
  val mostPixels: Long = 16L * 1024L * 1024L

  /** The longest side, in pixels, a picture is decoded at where nothing says how large it is shown: twice the screen's
    * longer side (`screenWide` by `screenHigh` pixels), and no less than 2048. */
  def side(screenWide: Int, screenHigh: Int): Int = math.max(2048, 2 * math.max(screenWide, screenHigh))

  /** The `inSampleSize` for a picture `w` by `h` pixels: the largest power of two that leaves it at least `wide` by
    * `high` (the pixels it is drawn at, 0 where that is not known), then doubled again while its longer side is more
    * than `side` or its pixels more than `most`. 1 for a picture whose size is not known. */
  def of(w: Int, h: Int, wide: Int, high: Int, side: Int, most: Long = mostPixels): Int =
    if (w <= 0 || h <= 0) 1
    else {
      var s = 1
      if (wide > 0 && high > 0) while (w / (s * 2) >= wide && h / (s * 2) >= high) s *= 2
      while (math.max(w, h) / s > side || (w.toLong / s) * (h.toLong / s) > most) s *= 2
      s
    }
}
