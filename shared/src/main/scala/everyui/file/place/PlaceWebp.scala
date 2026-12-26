package everyui.file.place

/** The place in a WebP: RIFF's chunks, each its type, its length (the low byte first) and its bytes, made an even length.
  * EXIF and XMP are chunks of their own. */
private[everyui] object PlaceWebp {
  def blank(b: PlaceBytes): Unit = {
    val size = b.int(4, true)
    if (size < 4 || !b.fits(8, size, b.total)) b.fail("a WebP cut short")
    else {
      val until = 8 + size
      var i = 12
      while (i < until && !b.unread) {
        val length = if (b.fits(i, 8, until)) b.int(i + 4, true) else -1
        val from = i + 8
        if (!b.fits(from, length, until)) b.fail("a WebP chunk cut short")
        else {
          if (b.has(i, "EXIF"))
            b.part(List((from, length)))(p => PlaceTiff.blank(p, if (p.has(0, "Exif\u0000\u0000")) 6 else 0))
          else if (b.has(i, "XMP ")) b.part(List((from, length)))(p => PlaceXmp.blank(p))
          else if (!picture(b, i) && b.mentions(from, from + length, "gpslatitude"))
            b.fail("a place kept in a way that is not known")
          i = from + length + length % 2
        }
      }
      if (!b.unread && until < b.total) PlaceTrailer.blank(b, until, b.total, false, 0)
    }
  }

  private def picture(b: PlaceBytes, i: Int): Boolean =
    b.has(i, "VP8") || b.has(i, "ALPH") || b.has(i, "ANMF") || b.has(i, "ANIM") || b.has(i, "ICCP")
}
