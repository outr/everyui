package everyui.file.place

/** The place in a JPEG: its segments read one after another from its start to its end, the EXIF, the XMP (with the
  * extended part, put together first) and Photoshop's resources (IPTC) among them blanked. */
private[everyui] object PlaceJpeg {
  private val Xmp = "http://ns.adobe.com/xap/1.0/"
  private val Extended = "http://ns.adobe.com/xmp/extension/"
  private val Photoshop = "Photoshop 3.0"
  // more pieces of one kind than any picture is cut into
  private val Most = 2000

  /** The JPEG that begins at `start`: just past its end. */
  def blank(b: PlaceBytes, start: Int): Int = {
    var fragments: List[PlaceFragment] = Nil
    var resources: List[(Int, Int)] = Nil
    var i = start + 2
    var open = true
    while (open && !b.unread) {
      if (b.at(i) != 0xff) b.fail("a JPEG with something between its segments")
      else {
        var m = i + 1
        while (b.at(m) == 0xff && !b.unread) m += 1
        val marker = b.at(m)
        if (marker == 0xd9) {
          open = false
          i = m + 1
        } else if (marker == 0x01 || (marker >= 0xd0 && marker <= 0xd7)) i = m + 1
        else if (marker == 0 || marker == 0xd8) b.fail("a JPEG whose segments cannot be read")
        else {
          val length = b.short(m + 1, false) - 2
          val from = m + 3
          if (!b.fits(from, length, b.total)) b.fail("a JPEG segment cut short")
          else {
            if (marker == 0xe1 && b.has(from, "Exif\u0000"))
              b.part(List((from + 6, length - 6)))(p => PlaceTiff.blank(p, 0))
            else if (marker == 0xe1 && headed(b, from, Xmp)) {
              val head = Xmp.length + 1
              b.part(List((from + head, length - head)))(p => PlaceXmp.blank(p))
            } else if (marker == 0xe1 && headed(b, from, Extended)) {
              // the header, then 32 letters, the whole's length and this piece's place in it
              val head = Extended.length + 1
              if (length < head + 40) b.fail("extended XMP cut short")
              else fragments = fragments ::: List(PlaceFragment(b.words(from + head, from + head + 32),
                b.int(from + head + 32, false), b.int(from + head + 36, false), from + head + 40, length - head - 40))
            } else if (marker == 0xed && headed(b, from, Photoshop)) {
              val head = Photoshop.length + 1
              resources = resources ::: List((from + head, length - head))
            } else if (marker == 0xed && b.has(from, "Adobe_Photoshop")) b.fail("Photoshop resources of an old kind, which are not read")
            else if (((marker >= 0xe0 && marker <= 0xef) || marker == 0xfe) && b.mentions(from, from + length, "gpslatitude"))
              b.fail("a place kept in a way that is not known")
            if (fragments.length > Most || resources.length > Most) b.fail("too many pieces of metadata")
            i = from + length
            if (marker == 0xda) i = scan(b, i)
          }
        }
      }
    }
    // one resource may run over from a segment to the next, so they are read as one
    if (resources.nonEmpty && !b.unread) b.part(resources)(p => PlacePhotoshop.blank(p))
    fragments.map(_.owner).distinct.foreach(owner => rejoined(b, fragments.filter(_.owner == owner).sortBy(_.offset)))
    i
  }

  private def headed(b: PlaceBytes, from: Int, header: String): Boolean =
    b.has(from, header) && b.at(from + header.length) == 0

  // one extended packet, its pieces in order: read only where all of it is there
  private def rejoined(b: PlaceBytes, pieces: List[PlaceFragment]): Unit = {
    var reached = 0
    pieces.foreach { p =>
      if (p.offset != reached || p.whole != pieces.head.whole) b.fail("extended XMP with a piece missing")
      reached += p.length
    }
    if (reached != pieces.head.whole) b.fail("extended XMP with a piece missing")
    if (!b.unread) b.part(pieces.map(p => (p.from, p.length)))(p => PlaceXmp.blank(p))
  }

  // past a scan's coded picture, which has a 0 after each 0xff of its own: at the marker that follows it
  private def scan(b: PlaceBytes, from: Int): Int = {
    var i = from
    var open = true
    while (open && !b.unread) {
      i = b.markFrom(i)
      if (b.at(i) == 0xff) {
        val c = b.at(i + 1)
        if (c == 0 || (c >= 0xd0 && c <= 0xd7)) i += 2
        else if (c == 0xff) i += 1
        else open = false
      }
    }
    i
  }
}
