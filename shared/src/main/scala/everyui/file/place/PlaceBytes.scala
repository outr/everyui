package everyui.file.place

/** A file's bytes as `PhotoPlace` reads and blanks them (`data`, its own copy, written in place), with how it went:
  * whether a place was `found`, and whether something could not be read (`unread`, and `why`, the first of them). A read
  * outside the bytes is a 0 and a failure rather than an exception, so whoever reads in a loop asks `unread`. Its
  * members' names are none of a collection's, which the Roku's compiler takes for the collection's own. */
private[everyui] final class PlaceBytes(val data: Array[Byte]) {
  /** How many bytes. */
  val total: Int = data.length

  private var removed: Boolean = false
  private var reason: String = ""
  // how many bytes have been gone over, as each is once or a few times in a file that is what it says
  private var spent: Long = 0L

  /** Whether a place was found, and blanked. */
  def found: Boolean = removed

  /** A place was found. */
  def mark(): Unit = removed = true

  /** Whether something could not be read. */
  def unread: Boolean = reason.nonEmpty

  /** The first thing that could not be. */
  def why: String = reason

  def fail(message: String): Unit = if (reason.isEmpty) reason = message

  // `length` more gone over: a file whose parts name the same bytes again and again is given up
  private def spend(length: Int): Unit = {
    spent += length.toLong
    if (spent > total.toLong * 64L + 1000000L) fail("parts that are read over and over")
  }

  /** Whether the `length` bytes from `from` on end at `limit` or before it. Neither number is trusted. */
  def fits(from: Int, length: Int, limit: Int): Boolean =
    from >= 0 && length >= 0 && limit <= total && from <= limit && length <= limit - from

  /** The byte at `i`, 0 to 255. */
  def at(i: Int): Int =
    if (i < 0 || i >= total) {
      fail("cut short")
      0
    } else data(i) & 255

  /** Two bytes as a number, the low one first where `little`. */
  def short(i: Int, little: Boolean): Int =
    if (little) at(i) + at(i + 1) * 256 else at(i) * 256 + at(i + 1)

  /** Four bytes as a number, -1 for one past what an Int holds (which no length or offset here can be). In arithmetic
    * rather than shifts, as an Int is wider on an iPhone. */
  def int(i: Int, little: Boolean): Int = {
    val high = if (little) at(i + 3) else at(i)
    if (high > 127) -1
    else if (little) high * 16777216 + at(i + 2) * 65536 + at(i + 1) * 256 + at(i)
    else high * 16777216 + at(i + 1) * 65536 + at(i + 2) * 256 + at(i + 3)
  }

  /** Whether `word` (each character a byte) stands at `i`; false where the bytes end first. */
  def has(i: Int, word: String): Boolean =
    if (!fits(i, word.length, total)) false
    else {
      var same = true
      var k = 0
      while (same && k < word.length) {
        if ((data(i + k) & 255) != word.charAt(k).toInt) same = false
        k += 1
      }
      same
    }

  /** Where `word`, in lower case, first stands in any case from `from` until `until`; -1 where it does not. */
  def seek(from: Int, until: Int, word: String): Int = {
    val first = word.charAt(0).toInt
    val last = math.min(until, total) - word.length
    var i = from
    var where = -1
    while (where < 0 && i <= last) {
      if (lower(i) == first) {
        var k = 1
        while (k < word.length && lower(i + k) == word.charAt(k).toInt) k += 1
        if (k == word.length) where = i
      }
      i += 1
    }
    if (i > from) spend(i - from)
    where
  }

  def mentions(from: Int, until: Int, word: String): Boolean = seek(from, until, word) >= 0

  private def lower(i: Int): Int = {
    val c = at(i)
    if (c >= 65 && c <= 90) c + 32 else c
  }

  /** The first 0xff from `from` on, `total` where there is none. Most of a photo is gone over by this, so it looks at
    * nothing but the bytes: on an iPhone each other thing asked of a byte is felt. */
  def markFrom(from: Int): Int = {
    val all = data
    val until = total
    var i = from
    while (i < until && all(i) != -1) i += 1
    i
  }

  /** The first zero from `from` on, `until` where there is none before it. */
  def zeroFrom(from: Int, until: Int): Int = {
    var i = from
    while (i < until && !unread && at(i) != 0) i += 1
    i
  }

  /** Whether there is nothing but zeros from `from` until `until`. */
  def zeros(from: Int, until: Int): Boolean = {
    var i = from
    while (i < until && !unread && at(i) == 0) i += 1
    i >= until
  }

  /** The bytes from `from` until `until` as words. */
  def words(from: Int, until: Int): String = new String(data.slice(from, until), "UTF-8")

  /** `length` bytes from `from` on, each made `value`. */
  def fill(from: Int, length: Int, value: Int): Unit =
    if (!fits(from, length, total)) fail("cut short")
    else {
      spend(length)
      var i = from
      while (i < from + length) {
        data(i) = value.toByte
        i += 1
      }
    }

  /** As `fill`, a place found: unless there is nothing there but zeros and spaces, which say nothing. */
  def wipe(from: Int, length: Int, value: Int): Unit =
    if (!fits(from, length, total)) fail("cut short")
    else {
      spend(length)
      var said = false
      var i = from
      while (i < from + length) {
        val c = at(i)
        if (c != 0 && c != 32) said = true
        i += 1
      }
      if (said) {
        fill(from, length, value)
        mark()
      }
    }

  /** `word`, each character a byte, written at `i`. */
  def write(i: Int, word: String): Unit =
    if (!fits(i, word.length, total)) fail("cut short")
    else {
      var k = 0
      while (k < word.length) {
        data(i + k) = word.charAt(k).toInt.toByte
        k += 1
      }
    }

  /** The pieces at `ranges` (where each begins, and its length), put together and read by `work` as bytes of their own:
    * what it blanks is blanked here, and what it cannot read is not read here either. */
  def part(ranges: List[(Int, Int)])(work: PlaceBytes => Unit): Unit = {
    var sum = 0
    ranges.foreach { r =>
      if (!fits(r._1, r._2, total) || r._2 > total - sum) fail("a part of it runs past its end")
      else sum += r._2
    }
    if (!unread) spend(sum)
    if (!unread) {
      val joined = new Array[Byte](sum)
      var to = 0
      ranges.foreach { r =>
        var i = 0
        while (i < r._2) {
          joined(to + i) = data(r._1 + i)
          i += 1
        }
        to += r._2
      }
      val inner = new PlaceBytes(joined)
      work(inner)
      if (inner.unread) fail(inner.why)
      else if (inner.found) {
        mark()
        var back = 0
        ranges.foreach { r =>
          var i = 0
          while (i < r._2) {
            data(r._1 + i) = joined(back + i)
            i += 1
          }
          back += r._2
        }
      }
    }
  }
}
