package everyui.file.place

/** The place in a TIFF's directories, which are what EXIF is too. A directory is a number of entries of twelve bytes (a
  * tag, a type, how many, and the value or where it is), then where the one after it is; offsets are from the header. The
  * GPS directory (tag 0x8825 names it) is left empty, its values zeros, so its readers find no place rather than one at
  * 0, 0; the XMP, IPTC and Photoshop blocks a TIFF keeps in entries are read as they are elsewhere, and a map's own
  * entries (GeoTIFF) blanked. */
private[everyui] object PlaceTiff {
  // more directories than any picture has: past them it is taken for one made to keep us busy
  private val Most = 512

  /** A whole TIFF or DNG, with any EXIF inside a picture kept in it. */
  def file(b: PlaceBytes): Unit = {
    blank(b, 0)
    var i = 0
    var inner = 0
    while (i >= 0 && !b.unread) {
      i = b.seek(i, b.total, "exif")
      if (i >= 0) {
        if (b.has(i, "Exif\u0000\u0000II*\u0000") || b.has(i, "Exif\u0000\u0000MM\u0000*")) {
          inner += 1
          if (inner > Most) b.fail("too many EXIF blocks") else blank(b, i + 6)
        }
        i += 4
      }
    }
  }

  /** The TIFF whose header is at `base`. */
  def blank(b: PlaceBytes, base: Int): Unit = {
    val little = b.has(base, "II")
    if (!little && !b.has(base, "MM")) b.fail("EXIF without its header")
    else if (b.short(base + 2, little) != 42) b.fail("not a TIFF of the kind that can be read")
    else {
      // where each directory still to read is, and whether another may follow it
      var waiting: List[(Int, Boolean)] = List((b.int(base + 4, little), true))
      var seen: List[Int] = Nil
      while (waiting.nonEmpty && !b.unread) {
        val from = waiting.head._1
        val chained = waiting.head._2
        waiting = waiting.tail
        if (seen.contains(from)) b.fail("EXIF directories that lead back to one another")
        else if (seen.length >= Most) b.fail("too many EXIF directories")
        else {
          seen = from :: seen
          waiting = directory(b, base, little, from, chained) ::: waiting
        }
      }
    }
  }

  /** Whether `length` bytes from `from`, counted from the header at `base`, are there. */
  private def inside(b: PlaceBytes, base: Int, from: Int, length: Int): Boolean = b.fits(from, length, b.total - base)

  // the directory at `from` read, and those it names
  private def directory(b: PlaceBytes, base: Int, little: Boolean, from: Int, chained: Boolean): List[(Int, Boolean)] = {
    var more: List[(Int, Boolean)] = Nil
    if (from < 8 || !inside(b, base, from, 2)) b.fail("an EXIF directory outside its block")
    else {
      val count = b.short(base + from, little)
      if (!inside(b, base, from + 2, count * 12)) b.fail("an EXIF directory cut short")
      else {
        var i = 0
        while (i < count && !b.unread) {
          val entry = base + from + 2 + i * 12
          val tag = b.short(entry, little)
          if (tag == 0x8825) pointers(b, base, little, entry).foreach(at => gps(b, base, little, at))
          else if (tag == 0x8769) more = more ::: pointers(b, base, little, entry).map(at => (at, false))
          else if (tag == 0x014a) more = more ::: pointers(b, base, little, entry).map(at => (at, true))
          else if (tag == 700) b.part(List(value(b, base, little, entry)))(p => PlaceXmp.blank(p))
          else if (tag == 33723) b.part(List(value(b, base, little, entry)))(p => PlaceIptc.blank(p))
          else if (tag == 34377) b.part(List(value(b, base, little, entry)))(p => PlacePhotoshop.blank(p))
          else if (map(tag)) {
            val held = value(b, base, little, entry)
            if (!b.unread) b.wipe(held._1, held._2, 0)
          }
          i += 1
        }
        // (a block that ends with its last entry names no other)
        val after = from + 2 + count * 12
        if (chained && !b.unread && inside(b, base, after, 4)) {
          val following = b.int(base + after, little)
          if (following != 0) more = more ::: List((following, true))
        }
      }
    }
    more
  }

  // GeoTIFF's: the scale, the tie points, the transformation and the keys' three
  private def map(tag: Int): Boolean =
    tag == 33550 || tag == 33922 || tag == 34264 || tag == 34735 || tag == 34736 || tag == 34737

  // the directories an entry names; one at 0 is none, as some programs leave it that take a directory out
  private def pointers(b: PlaceBytes, base: Int, little: Boolean, entry: Int): List[Int] = {
    val kind = b.short(entry + 2, little)
    val held = value(b, base, little, entry)
    var list: List[Int] = Nil
    if (kind != 4 && kind != 13) b.fail("an EXIF directory named by something other than an offset")
    else if (held._2 > PlaceTiff.Most * 4) b.fail("too many EXIF directories")
    else {
      var i = 0
      while (i < held._2 && !b.unread) {
        val at = b.int(held._1 + i, little)
        if (at != 0) list = list ::: List(at)
        i += 4
      }
    }
    list
  }

  // where an entry's value is in the bytes, and its length: in the entry itself where it is four bytes or fewer
  private def value(b: PlaceBytes, base: Int, little: Boolean, entry: Int): (Int, Int) = {
    val each = width(b.short(entry + 2, little))
    val count = b.int(entry + 4, little)
    if (each == 0 || count < 0 || count > (b.total - base) / each) {
      b.fail("an EXIF value that cannot be read")
      (0, 0)
    } else {
      val length = count * each
      if (length <= 4) (entry + 8, length)
      else {
        val from = b.int(entry + 8, little)
        if (inside(b, base, from, length)) (base + from, length)
        else {
          b.fail("an EXIF value outside its block")
          (0, 0)
        }
      }
    }
  }

  // how many bytes one of a type's values takes; 0 for no type there is
  private def width(kind: Int): Int =
    if (kind == 1 || kind == 2 || kind == 6 || kind == 7) 1
    else if (kind == 3 || kind == 8) 2
    else if (kind == 4 || kind == 9 || kind == 11 || kind == 13) 4
    else if (kind == 5 || kind == 10 || kind == 12) 8
    else 0

  // the GPS directory at `from` emptied; one with nothing in it but its version (tag 0) says nothing
  private def gps(b: PlaceBytes, base: Int, little: Boolean, from: Int): Unit =
    if (from < 8 || !inside(b, base, from, 2)) b.fail("a GPS directory outside its block")
    else {
      val count = b.short(base + from, little)
      if (!inside(b, base, from + 2, count * 12)) b.fail("a GPS directory cut short")
      else {
        var said = false
        var values: List[(Int, Int)] = Nil
        var i = 0
        while (i < count && !b.unread) {
          val entry = base + from + 2 + i * 12
          if (b.short(entry, little) != 0) said = true
          values = value(b, base, little, entry) :: values
          i += 1
        }
        if (said && !b.unread) {
          values.foreach(v => b.fill(v._1, v._2, 0))
          b.fill(base + from, 2 + count * 12, 0)
          b.mark()
        }
      }
    }
}
