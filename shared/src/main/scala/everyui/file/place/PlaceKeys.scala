package everyui.file.place

/** The place among a video's keys: "keys" names them (com.apple.quicktime.location.ISO6709), and "ilst" has an item for
  * each, its type the key's number from 1, or, without "keys", a type of its own ("©xyz"). An item's words are made
  * spaces, and it stays, since the others are found by their numbers. */
private[everyui] object PlaceKeys {
  /** The boxes of a "meta", from `from` until `until`. */
  def blank(b: PlaceBytes, from: Int, until: Int): Unit = {
    val list = PlaceBoxes.child(b, from, until, "ilst")
    val keys = PlaceBoxes.child(b, from, until, "keys")
    if (list >= 0 && !b.unread) {
      val places = if (keys < 0) Nil else named(b, PlaceBoxes.body(b, keys), PlaceBoxes.ending(b, keys, until))
      PlaceBoxes.each(b, PlaceBoxes.body(b, list), PlaceBoxes.ending(b, list, until)) { (at, body, ends) =>
        val own = b.has(at + 4, "\u00a9xyz") || b.has(at + 4, "loci") ||
          (b.has(at + 4, "----") && says(b, body, ends))
        if (own || places.contains(b.int(at + 4, false))) item(b, body, ends)
      }
    }
  }

  // the numbers of the keys that are of a place
  private def named(b: PlaceBytes, body: Int, until: Int): List[Int] = {
    var places: List[Int] = Nil
    val count = b.int(body + 4, false)
    var at = body + 8
    var i = 1
    while (i <= count && !b.unread) {
      val size = if (b.fits(at, 8, until)) b.int(at, false) else -1
      if (size < 8 || !b.fits(at, size, until)) b.fail("a video's keys cut short")
      else {
        if (says(b, at + 8, at + size)) places = i :: places
        at += size
      }
      i += 1
    }
    if (count < 0) b.fail("a video's keys that cannot be read")
    places
  }

  private def says(b: PlaceBytes, from: Int, until: Int): Boolean =
    b.mentions(from, until, "location") || b.mentions(from, until, "gps") || b.mentions(from, until, "latitude") ||
      b.mentions(from, until, "longitude")

  // an item's values: in "data" boxes, each its type (1 is words), a language, then the value
  private def item(b: PlaceBytes, from: Int, until: Int): Unit =
    PlaceBoxes.each(b, from, until) { (at, body, ends) =>
      if (b.has(at + 4, "data")) {
        if (ends - body < 8) b.fail("a video's key cut short")
        else b.wipe(body + 8, ends - body - 8, if (b.int(body, false) == 1) 32 else 0)
      }
    }
}
