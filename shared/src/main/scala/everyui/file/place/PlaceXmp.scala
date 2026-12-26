package everyui.file.place

/** The place in an XMP packet (XML, as UTF-8): each property that is one, written as an attribute or as an element with
  * all it holds, made spaces, which XML has between its tags anyway. A property is known by its name whatever its prefix,
  * since a packet chooses its own: EXIF's and a drone's GPS…, Photoshop's City, State and Country, IPTC's Location,
  * CountryCode, LocationShown and LocationCreated with what they hold, and a few more. */
private[everyui] object PlaceXmp {
  private val names: List[String] = List("city", "state", "country", "countrycode", "countryname", "provincestate",
    "sublocation", "worldregion", "shotlocation", "spatial", "coverage", "latitude", "longitude", "lat", "long", "lon")

  /** The packet that is all of `b`. */
  def blank(b: PlaceBytes): Unit = {
    var i = 0
    var depth = 0
    var tags = 0
    // where the element being blanked begins and how deep it is; -1 outside one
    var place = -1
    var placeDepth = 0
    while (i < b.total && !b.unread) {
      if (b.at(i) != 60) i += 1
      else if (b.has(i, "<!--")) i = past(b, i + 4, "-->")
      else if (b.has(i, "<![CDATA[")) i = past(b, i + 9, "]]>")
      else if (b.has(i, "<?")) i = past(b, i + 2, "?>")
      else if (b.has(i, "</")) {
        i = past(b, i + 2, ">")
        depth -= 1
        if (depth < 0) b.fail("XMP that closes what it did not open")
        else if (place >= 0 && depth == placeDepth) {
          if (!b.unread) spaces(b, place, i)
          place = -1
        }
      } else {
        val from = i
        val named = nameEnd(b, from + 1)
        if (named == from + 1) b.fail("XMP that is not XML as UTF-8")
        else {
          tags += 1
          i = attributes(b, named)
          if (!b.unread) {
            val alone = b.at(i - 2) == 47
            val placed = place < 0 && isPlace(b, from + 1, named)
            if (alone) {
              if (placed) spaces(b, from, i)
            } else {
              if (placed) {
                place = from
                placeDepth = depth
              }
              depth += 1
            }
          }
        }
      }
    }
    if (!b.unread) {
      if (depth != 0) b.fail("XMP cut short")
      else if (tags == 0 && !b.zeros(0, b.total) && !blankText(b)) b.fail("XMP that is not XML as UTF-8")
    }
  }

  // a tag's attributes read from the end of its name, those that say a place blanked: past its ">"
  private def attributes(b: PlaceBytes, from: Int): Int = {
    var i = from
    var open = true
    while (open && !b.unread) {
      val c = b.at(i)
      if (space(c)) i += 1
      else if (c == 62) {
        open = false
        i += 1
      } else if (c == 47 && b.at(i + 1) == 62) {
        open = false
        i += 2
      } else {
        val named = nameEnd(b, i)
        val sign = afterSpace(b, named)
        val quote = afterSpace(b, sign + 1)
        val mark = b.at(quote)
        if (named == i || b.at(sign) != 61 || (mark != 34 && mark != 39)) b.fail("XMP whose tags cannot be read")
        else {
          val close = past(b, quote + 1, if (mark == 34) "\"" else "'")
          if (!b.unread && close - quote > 2 && isPlace(b, i, named)) spaces(b, i, close)
          i = close
        }
      }
    }
    i
  }

  private def spaces(b: PlaceBytes, from: Int, until: Int): Unit = b.wipe(from, until - from, 32)

  private def blankText(b: PlaceBytes): Boolean = {
    var i = 0
    while (i < b.total && (b.at(i) == 0 || space(b.at(i)))) i += 1
    i >= b.total
  }

  private def space(c: Int): Boolean = c == 32 || c == 9 || c == 10 || c == 13

  private def afterSpace(b: PlaceBytes, from: Int): Int = {
    var i = from
    while (space(b.at(i)) && !b.unread) i += 1
    i
  }

  // just past the next `word`, which must come
  private def past(b: PlaceBytes, from: Int, word: String): Int = {
    val at = b.seek(from, b.total, word)
    if (at < 0) {
      b.fail("XMP cut short")
      b.total
    } else at + word.length
  }

  // where a name begun at `from` ends: at `from` where none begins there
  private def nameEnd(b: PlaceBytes, from: Int): Int = {
    var i = from
    while (i < b.total && nameByte(b.at(i), i == from)) i += 1
    i
  }

  private def nameByte(c: Int, first: Boolean): Boolean =
    (c >= 97 && c <= 122) || (c >= 65 && c <= 90) || c == 95 || c >= 128 ||
      (!first && ((c >= 48 && c <= 58) || c == 45 || c == 46))

  private def isPlace(b: PlaceBytes, from: Int, until: Int): Boolean =
    if (until - from > 200) false else named(b.words(from, until))

  /** Whether a property of this name ("exif:GPSLatitude") says a place. */
  def named(name: String): Boolean = {
    val lower = name.toLowerCase
    val local = lower.substring(lower.lastIndexOf(":") + 1)
    !lower.startsWith("xmlns") && (local.startsWith("gps") || local.startsWith("location") || names.contains(local))
  }
}
