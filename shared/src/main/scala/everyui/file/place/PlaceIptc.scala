package everyui.file.place

/** The place in an IPTC record (IIM): fields one after another, each 0x1c, its record, its number, its length and its
  * words. The city, the part of it, the province, the country and its code, and the place written about, all in record 2,
  * are made spaces. */
private[everyui] object PlaceIptc {
  private val fields: List[Int] = List(26, 27, 90, 92, 95, 100, 101)

  /** The record that is all of `b`. */
  def blank(b: PlaceBytes): Unit = {
    var i = 0
    while (i < b.total && !b.unread) {
      val c = b.at(i)
      // zeros at the end make it an even length
      if (c == 0 && b.zeros(i, b.total)) i = b.total
      else if (c != 0x1c) b.fail("IPTC fields that cannot be read")
      else {
        val record = b.at(i + 1)
        val field = b.at(i + 2)
        var length = b.short(i + 3, false)
        var from = i + 5
        // a field longer than 32767 says in how many bytes its length is written
        if (length >= 32768) {
          val bytes = length - 32768
          if (bytes != 4) b.fail("an IPTC field whose length cannot be read")
          length = b.int(from, false)
          from += 4
        }
        if (!b.fits(from, length, b.total)) b.fail("an IPTC field cut short")
        else {
          if (record == 2 && fields.contains(field)) b.wipe(from, length, 32)
          i = from + length
        }
      }
    }
  }
}
