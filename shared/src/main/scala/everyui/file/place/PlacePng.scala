package everyui.file.place

/** The place in a PNG: chunks one after another, each its length, its type, its bytes and a checksum (CRC-32) of the last
  * two, made again for each that is written to. EXIF is a chunk of its own (eXIf), XMP a text of a name of its own
  * (iTXt), and some programs write EXIF's fields as texts by their names. */
private[everyui] object PlacePng {
  // compressed texts a person or a program writes that are not metadata of another kind
  private val plain: List[String] = List("title", "author", "description", "copyright", "creation time", "software",
    "disclaimer", "warning", "source", "comment", "raw profile type icc", "raw profile type icm")

  def blank(b: PlaceBytes): Unit = {
    var i = 8
    var open = true
    while (open && !b.unread) {
      val length = b.int(i, false)
      val from = i + 8
      if (!b.fits(from, length, b.total - 4)) b.fail("a PNG chunk cut short")
      else {
        val changed = chunk(b, i + 4, from, length)
        if (changed && !b.unread) seal(b, i + 4, length + 4)
        if (b.has(i + 4, "IEND")) open = false
        i = from + length + 4
      }
    }
    if (!b.unread) PlaceTrailer.blank(b, i, b.total, false, 0)
  }

  // one chunk's place blanked: whether it was written to
  private def chunk(b: PlaceBytes, kind: Int, from: Int, length: Int): Boolean = {
    // told apart from what was found before it, by reading it as bytes of its own
    var changed = false
    if (b.has(kind, "eXIf") || b.has(kind, "iTXt") || b.has(kind, "tEXt") || b.has(kind, "zTXt"))
      b.part(List((from, length))) { p =>
        if (b.has(kind, "eXIf")) PlaceTiff.blank(p, if (p.has(0, "Exif\u0000\u0000")) 6 else 0)
        else text(p, b.has(kind, "iTXt"), b.has(kind, "zTXt"))
        changed = p.found
      }
    else if (!b.has(kind, "IDAT") && !b.has(kind, "fdAT") && b.mentions(from, from + length, "gpslatitude"))
      b.fail("a place kept in a way that is not known")
    changed
  }

  // a text: its name, a 0, then the text, with (iTXt) whether it is compressed, how, its language and its name in it
  private def text(p: PlaceBytes, international: Boolean, compressed: Boolean): Unit = {
    val named = p.zeroFrom(0, p.total)
    if (named >= p.total) p.fail("a PNG text cut short")
    else {
      val name = p.words(0, named).toLowerCase
      val packed = compressed || (international && p.at(named + 1) != 0)
      if (packed) {
        if (!plain.contains(name)) p.fail("a compressed PNG text, which is not read")
      } else {
        var from = named + 1
        if (international) {
          val language = p.zeroFrom(named + 3, p.total)
          from = p.zeroFrom(language + 1, p.total) + 1
        }
        if (from > p.total) p.fail("a PNG text cut short")
        else if (name == "xml:com.adobe.xmp") {
          // (read on its own, as its name and the zeros after it are no XML)
          p.part(List((from, p.total - from)))(x => PlaceXmp.blank(x))
        }
        else if (name.startsWith("raw profile type") && !plain.contains(name))
          p.fail("metadata written into a PNG as digits, which is not read")
        else if (PlaceXmp.named(name)) p.wipe(from, p.total - from, 32)
        else if (p.mentions(from, p.total, "gpslatitude")) p.fail("a place kept in a way that is not known")
      }
    }
  }

  // the checksum of the `length` bytes from `from` on, written after them
  private def seal(b: PlaceBytes, from: Int, length: Int): Unit = {
    var crc = -1
    var i = from
    while (i < from + length) {
      crc = crc ^ b.at(i)
      var k = 0
      while (k < 8) {
        crc = if ((crc & 1) != 0) (crc >>> 1) ^ 0xedb88320 else crc >>> 1
        k += 1
      }
      i += 1
    }
    crc = crc ^ -1
    b.fill(from + length, 1, (crc >>> 24) & 255)
    b.fill(from + length + 1, 1, (crc >>> 16) & 255)
    b.fill(from + length + 2, 1, (crc >>> 8) & 255)
    b.fill(from + length + 3, 1, crc & 255)
  }
}
