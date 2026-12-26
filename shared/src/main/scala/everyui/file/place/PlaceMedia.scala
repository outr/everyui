package everyui.file.place

/** The place in a file made of boxes: a HEIC's, a HEIF's or an AVIF's EXIF and XMP (PlaceItems), and a video's location,
  * which an iPhone writes among its keys (PlaceKeys) and Android as a box of its own. Such a box is made an empty one of
  * the kind there is to be passed over ("free"), as long as it was. */
private[everyui] object PlaceMedia {
  // boxes within boxes deeper than any file has them
  private val Deepest = 16
  // the boxes a file is made of, as far as one put after a picture is followed
  private val outer: List[String] = List("ftyp", "styp", "moov", "mdat", "meta", "free", "skip", "wide", "uuid", "moof",
    "mfra", "sidx", "ssix", "prft", "pdin", "pnot", "mpvd", "sefd", "jumb")
  // XMP's own uuid
  private val xmp: List[Int] = List(0xbe, 0x7a, 0xcf, 0xcb, 0x97, 0xa9, 0x42, 0xe8, 0x9c, 0x71, 0x99, 0x94, 0x91, 0xe3,
    0xaf, 0xac)

  /** Whether the bytes begin as such a file does (an old MOV has no "ftyp"). */
  def begins(b: PlaceBytes): Boolean = List("ftyp", "moov", "mdat", "wide", "free", "skip", "pnot").exists(k => b.has(4, k))

  /** The file from `origin` until `limit`: where it ends, which is before `limit` only for one put after a picture
    * (`embedded`), at the first thing that is no box of a file's. */
  def blank(b: PlaceBytes, origin: Int, limit: Int, embedded: Boolean, depth: Int): Int = {
    var i = origin
    var known = false
    var open = true
    if (depth > Deepest) b.fail("boxes within boxes without end")
    // Canon's raw files keep their EXIF in boxes of Canon's own
    if (b.has(origin + 8, "crx ")) b.fail("a raw file of a kind that is not read")
    while (i < limit && open && !b.unread) {
      if (embedded && !outer.exists(k => b.has(i + 4, k))) open = false
      else {
        val size = PlaceBoxes.length(b, i, limit, true)
        if (size > 0) {
          if (top(b, i, PlaceBoxes.body(b, i), i + size, origin, limit, depth)) known = true
          i += size
        }
      }
    }
    if (!known) b.fail("neither a picture nor a video that can be read")
    i
  }

  // one of the file's own boxes: whether it is what says what the file holds
  private def top(b: PlaceBytes, at: Int, body: Int, until: Int, origin: Int, limit: Int, depth: Int): Boolean =
    if (b.has(at + 4, "moov")) {
      holder(b, body, until, origin, limit, depth + 1)
      true
    } else if (b.has(at + 4, "meta")) meta(b, body, until, origin, limit)
    else {
      // a moving photo's video, and Samsung's list
      if (b.has(at + 4, "mpvd")) blank(b, body, until, false, depth + 1)
      else if (b.has(at + 4, "sefd")) PlaceTrailer.blank(b, body, until, true, depth + 1)
      else other(b, at, body, until)
      false
    }

  // a box that holds others: the film, a track of it, or what is said of either
  private def holder(b: PlaceBytes, from: Int, until: Int, origin: Int, limit: Int, depth: Int): Unit =
    if (depth > Deepest) b.fail("boxes within boxes without end")
    else PlaceBoxes.each(b, from, until) { (at, body, ends) =>
      if (b.has(at + 4, "trak") || b.has(at + 4, "udta")) holder(b, body, ends, origin, limit, depth + 1)
      else if (b.has(at + 4, "mdia")) track(b, body, ends, origin, limit)
      else if (b.has(at + 4, "meta")) meta(b, body, ends, origin, limit)
      else if (b.has(at + 4, "\u00a9xyz") || b.has(at + 4, "loci")) {
        b.wipe(body, ends - body, 0)
        b.write(at + 4, "free")
      }
      else if (b.has(at + 4, "XMP_")) b.part(List((body, ends - body)))(p => PlaceXmp.blank(p))
      else if (b.has(at + 4, "cmov")) b.fail("a film whose description is compressed, which is not read")
      else other(b, at, body, ends)
    }

  // a box of no kind read above: XMP by its uuid, or one that says it has a place in it
  private def other(b: PlaceBytes, at: Int, body: Int, until: Int): Unit =
    if (b.has(at + 4, "uuid") && isXmp(b, body, until)) b.part(List((body + 16, until - body - 16)))(p => PlaceXmp.blank(p))
    else if (b.has(at + 4, "gps ")) b.fail("a camera's own record of its places, which is not read")
    else if (!b.has(at + 4, "mdat") && b.mentions(body, until, "gpslatitude"))
      b.fail("a place kept in a way that is not known")

  private def isXmp(b: PlaceBytes, body: Int, until: Int): Boolean =
    if (until - body < 16) false
    else {
      var same = true
      var i = 0
      while (i < 16) {
        if (b.at(body + i) != xmp(i)) same = false
        i += 1
      }
      same
    }

  // a "meta" box, which has four bytes of its own first but in a MOV: whether it holds a picture's items
  private def meta(b: PlaceBytes, body: Int, until: Int, origin: Int, limit: Int): Boolean = {
    val from = if (b.has(body + 4, "hdlr")) body else body + 4
    PlaceKeys.blank(b, from, until)
    PlaceBoxes.each(b, from, until) { (at, inner, ends) =>
      if (!b.has(at + 4, "idat")) other(b, at, inner, ends)
    }
    if (b.unread) false else PlaceItems.blank(b, from, until, origin, limit)
  }

  // a track's media: pictures and sound say no place, but a camera may write where it is at each moment into a track of
  // its own, or as words under the picture
  private def track(b: PlaceBytes, from: Int, until: Int, origin: Int, limit: Int): Unit = {
    val handler = PlaceBoxes.child(b, from, until, "hdlr")
    if (handler < 0) { if (!b.unread) b.fail("a track that does not say what it is") }
    else {
      val kind = PlaceBoxes.body(b, handler) + 8
      if (List("text", "sbtl", "subt").exists(k => b.has(kind, k))) {
        if (b.mentions(origin, limit, "latitude") || b.mentions(origin, limit, "gps ("))
          b.fail("a track of words that may say a place")
      }
      else if (!List("vide", "soun", "auxv", "pict", "tmcd", "hint", "clcp").exists(k => b.has(kind, k)))
        samples(b, from, until)
    }
  }

  // a track of data, which its sample description tells the kind of: an iPhone's, whose keys are named there, and the one
  // of a Pixel's moving photo have no place; what is in any other is not known
  private def samples(b: PlaceBytes, from: Int, until: Int): Unit = {
    val described = within(b, within(b, within(b, (from, until), "minf"), "stbl"), "stsd")
    if (described._1 < 0) b.fail("a track that does not say what it holds")
    else PlaceBoxes.each(b, described._1 + 8, described._2) { (at, body, ends) =>
      val harmless = (b.has(at + 4, "mebx") && !b.mentions(body, ends, "location")) ||
        (b.has(at + 4, "mett") && b.mentions(body, ends, "-image-meta"))
      if (!harmless) b.fail("a track of data that may say a place")
    }
  }

  // what the box of type `kind` within `range` holds, from and until; -1 where there is none
  private def within(b: PlaceBytes, range: (Int, Int), kind: String): (Int, Int) = {
    val at = if (range._1 < 0) -1 else PlaceBoxes.child(b, range._1, range._2, kind)
    if (at < 0) (-1, -1) else (PlaceBoxes.body(b, at), PlaceBoxes.ending(b, at, range._2))
  }
}
