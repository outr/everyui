package everyui.file.place

/** The place in a GIF, which has only XMP to say it in: an extension named "XMP DataXMP", the packet as it is, then 258
  * bytes that bring a reader who takes the packet for blocks of the usual kind to the end of it. Those are followed
  * here too, so a blanked packet, spaces for letters, ends where it did. */
private[everyui] object PlaceGif {
  private val Ending = 258

  def blank(b: PlaceBytes): Unit = {
    var i = 13 + colours(b.at(10))
    var open = true
    while (open && !b.unread) {
      val c = b.at(i)
      if (c == 0x3b) {
        open = false
        i += 1
      } else if (c == 0x2c) i = blocks(b, i + 11 + colours(b.at(i + 9)))
      else if (c == 0x21) {
        if (b.at(i + 1) == 0xff && b.at(i + 2) == 11 && b.has(i + 3, "XMP DataXMP")) {
          val from = i + 14
          i = blocks(b, from)
          if (!b.unread) {
            if (i - from < Ending) b.fail("a GIF's XMP cut short")
            else b.part(List((from, i - from - Ending)))(p => PlaceXmp.blank(p))
          }
        } else i = blocks(b, i + 2)
      } else b.fail("a GIF whose blocks cannot be read")
    }
    if (!b.unread) PlaceTrailer.blank(b, i, b.total, false, 0)
  }

  // how many bytes the table of colours takes that `flags` tell of
  private def colours(flags: Int): Int = {
    var size = 0
    if (flags >= 128) {
      size = 6
      var i = 0
      while (i < flags % 8) {
        size = size * 2
        i += 1
      }
    }
    size
  }

  // past blocks, each its length and its bytes, up to the one of none
  private def blocks(b: PlaceBytes, from: Int): Int = {
    var i = from
    while (b.at(i) != 0 && !b.unread) i += b.at(i) + 1
    i + 1
  }
}
