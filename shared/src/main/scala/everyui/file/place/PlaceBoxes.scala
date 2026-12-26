package everyui.file.place

/** The boxes HEIC, AVIF, MP4 and MOV are made of: a length that counts itself, a type of four letters and what the box
  * holds, other boxes among it. A length of 1 has the true one after the type, in eight bytes; 0 is a last box that runs
  * to the file's end. */
private[everyui] object PlaceBoxes {
  /** The length of the box at `at`, which ends at `limit` or before it; -1, and a failure, where it does not. `last`
    * where the box may be one that runs to the end. */
  def length(b: PlaceBytes, at: Int, limit: Int, last: Boolean): Int = {
    val said = if (b.fits(at, 8, limit)) b.int(at, false) else -1
    val size =
      if (said == 0 && last) limit - at
      else if (said == 1) {
        if (b.fits(at, 16, limit) && b.int(at + 8, false) == 0) math.max(b.int(at + 12, false), 15) else -1
      } else said
    if (size < 8 || (said == 1 && size < 16) || !b.fits(at, size, limit)) {
      b.fail("a box cut short")
      -1
    } else size
  }

  /** Where what the box at `at` holds begins. */
  def body(b: PlaceBytes, at: Int): Int = if (b.int(at, false) == 1) at + 16 else at + 8

  /** `work` for each box from `from` until `until`: where it is, where what it holds begins, and where it ends. Fewer
    * than eight bytes left over are zeros (QuickTime ends some lists with four). */
  def each(b: PlaceBytes, from: Int, until: Int)(work: (Int, Int, Int) => Unit): Unit = {
    var i = from
    while (i < until && !b.unread) {
      if (until - i < 8) {
        if (!b.zeros(i, until)) b.fail("a box cut short")
        i = until
      } else {
        val size = length(b, i, until, false)
        if (size > 0) {
          work(i, body(b, i), i + size)
          i += size
        }
      }
    }
  }

  /** The first box of type `kind` from `from` until `until`; -1 where there is none. */
  def child(b: PlaceBytes, from: Int, until: Int, kind: String): Int = {
    var where = -1
    each(b, from, until)((at, body, ends) => if (where < 0 && b.has(at + 4, kind)) where = at)
    where
  }

  /** Where the box at `at` ends, one `child` found. */
  def ending(b: PlaceBytes, at: Int, until: Int): Int = at + math.max(0, length(b, at, until, false))
}
