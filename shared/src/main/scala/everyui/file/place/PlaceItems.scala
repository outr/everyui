package everyui.file.place

/** The place in the items a HEIC, a HEIF or an AVIF is made of: "iinf" says what each is, and "iloc" where its bytes are,
  * in one piece or several, anywhere in the file or in the "idat" beside it. The EXIF and the XMP among them are put
  * together, blanked, and written back where they were. */
private[everyui] object PlaceItems {
  private val Exif = 1
  private val Xmp = 2
  private val Other = 3
  // more items of metadata than any picture has
  private val Most = 64

  /** The boxes of a "meta", from `from` until `until`, in the file from `origin` until `limit`: whether it has items. */
  def blank(b: PlaceBytes, from: Int, until: Int, origin: Int, limit: Int): Boolean = {
    val info = PlaceBoxes.child(b, from, until, "iinf")
    if (info < 0) false
    else {
      val items = wanted(b, PlaceBoxes.body(b, info), PlaceBoxes.ending(b, info, until))
      if (items.length > Most) b.fail("too many items of metadata")
      else if (items.nonEmpty && !b.unread) {
        val places = PlaceBoxes.child(b, from, until, "iloc")
        val held = PlaceBoxes.child(b, from, until, "idat")
        if (places < 0) b.fail("a picture that does not say where its parts are")
        else locate(b, PlaceBoxes.body(b, places), PlaceBoxes.ending(b, places, until), items, (origin, limit),
          if (held < 0) (0, 0) else (PlaceBoxes.body(b, held), PlaceBoxes.ending(b, held, until)))
      }
      true
    }
  }

  // the items of metadata: each one's number, and which kind it is
  private def wanted(b: PlaceBytes, body: Int, until: Int): List[(Int, Int)] = {
    var items: List[(Int, Int)] = Nil
    PlaceBoxes.each(b, if (b.at(body) == 0) body + 6 else body + 8, until) { (at, inner, ends) =>
      if (b.has(at + 4, "infe")) {
        val version = b.at(inner)
        // from version 3 an item's number is four bytes
        val wide = if (version == 3) 2 else 0
        val kind = inner + 8 + wide
        if (version != 2 && version != 3) b.fail("a picture's parts described in a way that is not read")
        else if (!b.fits(kind, 4, ends)) b.fail("a box cut short")
        else {
          val number = if (version == 3) b.int(inner + 4, false) else b.short(inner + 4, false)
          val found =
            if (b.has(kind, "Exif")) Exif
            else if (b.has(kind, "mime")) typed(b, kind + 4, ends) else 0
          if (found != 0) {
            if (b.short(inner + 6 + wide, false) != 0) b.fail("metadata that is encrypted")
            items = (number, found) :: items
          }
        }
      }
    }
    items
  }

  // a "mime" item's kind, by its content type, after its name; one compressed cannot be read
  private def typed(b: PlaceBytes, from: Int, until: Int): Int = {
    val kind = b.zeroFrom(from, until) + 1
    val ends = b.zeroFrom(kind, until)
    if (kind > until) {
      b.fail("a box cut short")
      0
    } else {
      if (ends + 1 < until && b.at(ends + 1) != 0) b.fail("metadata that is compressed")
      if (b.words(kind, ends).toLowerCase == "application/rdf+xml") Xmp else Other
    }
  }

  // "iloc" read, and each item in `items` blanked where it says it is
  private def locate(b: PlaceBytes, body: Int, until: Int, items: List[(Int, Int)], file: (Int, Int),
                     held: (Int, Int)): Unit = {
    val version = b.at(body)
    val offsets = b.at(body + 4) / 16
    val lengths = b.at(body + 4) % 16
    val bases = b.at(body + 5) / 16
    val indexes = if (version == 0) 0 else b.at(body + 5) % 16
    val count = if (version < 2) b.short(body + 6, false) else b.int(body + 6, false)
    var i = if (version < 2) body + 8 else body + 10
    var left = items
    if (version > 2 || count < 0 || lengths == 0) b.fail("a picture whose parts are placed in a way that is not read")
    var n = 0
    while (n < count && !b.unread) {
      val number = if (version < 2) b.short(i, false) else b.int(i, false)
      i += (if (version < 2) 2 else 4)
      var method = 0
      if (version > 0) {
        method = b.short(i, false) % 16
        i += 2
      }
      val elsewhere = b.short(i, false) != 0
      val base = whole(b, i + 2, bases)
      i += 2 + bases
      val extents = b.short(i, false)
      i += 2
      val each = indexes + offsets + lengths
      if (!b.fits(i, extents * each, until)) b.fail("a box cut short")
      else {
        val kinds = items.filter(_._1 == number)
        if (kinds.nonEmpty) {
          if (elsewhere || method > 1 || extents > 2000) b.fail("metadata kept where it is not read")
          else {
            val area = if (method == 0) file else held
            var ranges: List[(Int, Int)] = Nil
            var e = 0
            while (e < extents && !b.unread) {
              val at = i + e * each + indexes
              ranges = ranges ::: List(range(b, area, base, whole(b, at, offsets), whole(b, at + offsets, lengths)))
              e += 1
            }
            if (ranges.isEmpty) b.fail("metadata that is nowhere")
            if (!b.unread) kinds.foreach(k => b.part(ranges)(p => item(p, k._2)))
            left = left.filter(_._1 != number)
          }
        }
        i += extents * each
      }
      n += 1
    }
    if (left.nonEmpty) b.fail("metadata that is nowhere")
  }

  // a number of none, four or eight bytes; -1 for one past what an Int holds
  private def whole(b: PlaceBytes, at: Int, width: Int): Int =
    if (width == 0) 0
    else if (width == 4) b.int(at, false)
    else if (width == 8 && b.int(at, false) == 0) b.int(at + 4, false)
    else -1

  // the piece at `base` and `offset` from the start of `area`, which it must lie in
  private def range(b: PlaceBytes, area: (Int, Int), base: Int, offset: Int, length: Int): (Int, Int) = {
    val room = area._2 - area._1
    if (base < 0 || offset < 0 || length <= 0 || base > room || offset > room - base || length > room - base - offset) {
      b.fail("metadata outside its file")
      (0, 0)
    } else (area._1 + base + offset, length)
  }

  private def item(p: PlaceBytes, kind: Int): Unit =
    if (kind == Exif) {
      // four bytes that say how far past them the TIFF header is: past "Exif" and two zeros, or none
      val skipped = p.int(0, false)
      if (skipped < 0 || skipped > p.total - 4) p.fail("EXIF without its header")
      else PlaceTiff.blank(p, 4 + skipped + (if (p.has(4 + skipped, "Exif\u0000\u0000")) 6 else 0))
    }
    else if (kind == Xmp) PlaceXmp.blank(p)
    else if (p.mentions(0, p.total, "gpslatitude")) p.fail("a place kept in a way that is not known")
}
