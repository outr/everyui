package everyui.file.place

/** What a phone puts after a picture's own end: another JPEG (a brightness map, a second lens's), the short video of a
  * moving photo, and Samsung's list of its own. Each picture and video there may say where it was taken as the first
  * does, and is read as it is; bytes that are none of these cannot be. */
private[everyui] object PlaceTrailer {
  /** The bytes from `from` until `until`. `samsung` where they are known to be Samsung's list, which says so at its end
    * where it follows a JPEG; `depth` how many files this is within. */
  def blank(b: PlaceBytes, from: Int, until: Int, samsung: Boolean, depth: Int): Unit = {
    val listed = samsung || (until - 4 >= from && b.has(until - 4, "SEFT"))
    if (listed) country(b, from, until)
    var strange = false
    var i = from
    while (i < until && !b.unread) {
      val c = b.at(i)
      if (c == 0xff && b.has(i + 1, "\u00d8\u00ff")) i = PlaceJpeg.blank(b, i)
      else if (b.has(i + 4, "ftyp")) i = PlaceMedia.blank(b, i, until, true, depth + 1)
      else {
        if (c != 0 && c != 0xff && c != 10 && c != 13 && c != 32) strange = true
        i += 1
      }
    }
    if (strange && !listed) b.fail("something after the picture's end that is not known")
  }

  // Samsung's list has the country the phone's network is in, by its number ("MCC_Data" and three digits)
  private def country(b: PlaceBytes, from: Int, until: Int): Unit = {
    var i = from
    while (i >= 0) {
      i = b.seek(i, until, "mcc_data")
      if (i >= 0) {
        i += 8
        while (i < until && b.at(i) >= 48 && b.at(i) <= 57) {
          if (b.at(i) != 48) {
            b.fill(i, 1, 48)
            b.mark()
          }
          i += 1
        }
      }
    }
  }
}
