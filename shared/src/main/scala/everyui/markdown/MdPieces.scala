package everyui.markdown

/** A paragraph's pieces (`MdBlock.Paragraph`), in order: the first `stored` from a store of a paragraph's settled
  * pieces (`PieceStore`), shared with every paragraph made as the same words grow, then `tail`, its own. A token
  * streaming onto the end of a long paragraph costs its last line's pieces and this, where a `List` of them cost a
  * cell for every piece before it: the part before a changed end is shared, as a list cannot share it. Read in order
  * (`walk`), by index (`apply`), or as a `List` (`toList`, made once). Equal to another of the same pieces. */
final class MdPieces private[markdown] (private[markdown] val store: PieceStore, private[markdown] val stored: Int,
                                        private[markdown] val tail: List[MdInline]) {
  /** How many pieces. */
  val size: Int = stored + MdPieces.length(tail)
  // the pieces as a list, made where asked for
  private var listed: List[MdInline] = null

  def isEmpty: Boolean = size == 0
  def nonEmpty: Boolean = size > 0

  /** Piece `i`, the first 0: at once where it is stored, else by a walk of the tail to it (read them in order with
    * `walk`). */
  def apply(i: Int): MdInline =
    if (i < 0 || i >= size) throw new IllegalArgumentException("no piece " + i.toString)
    else if (i < stored) store.items(i)
    else {
      var rest = tail
      var k = i - stored
      while (k > 0) {
        rest = rest.tail
        k -= 1
      }
      rest.head
    }

  /** A walk of the pieces in order from `from`, each read at once. */
  def walk(from: Int): PieceWalk = new PieceWalk(this, from)

  def head: MdInline = apply(0)
  def headOption: Option[MdInline] = if (isEmpty) None else Some(apply(0))
  def last: MdInline = apply(size - 1)

  /** The pieces as a `List`, made the first time it is asked for. */
  def toList: List[MdInline] = {
    if (listed == null) listed = if (stored == 0) tail else slice(0, size)
    listed
  }

  /** The pieces from `from` up to `until`, as a `List`: the tail itself where they are all of it. */
  def slice(from: Int, until: Int): List[MdInline] = {
    val a = math.max(0, from)
    val b = math.min(size, until)
    if (a >= b) Nil
    else if (a == stored && b == size) tail
    else {
      // those in the tail, from its end, then those stored
      var out: List[MdInline] = Nil
      if (b > stored) {
        var picked: List[MdInline] = Nil
        val w = walk(math.max(a, stored))
        while (w.place < b) picked = w.next() :: picked
        while (picked.nonEmpty) {
          out = picked.head :: out
          picked = picked.tail
        }
      }
      var i = math.min(b, stored) - 1
      while (i >= a) {
        out = store.items(i) :: out
        i -= 1
      }
      out
    }
  }

  /** These pieces then `more`, sharing these: none copied. */
  def ++(more: List[MdInline]): MdPieces =
    if (more.isEmpty) this
    else if (tail.isEmpty) new MdPieces(store, stored, more)
    else new MdPieces(store, stored, tail ::: more)

  /** These pieces then `more`, all stored: on the end of the store in place where these are the newest it has (a
    * paragraph's settled words going on), else in a store of their own. */
  private[markdown] def settled(more: List[MdInline]): MdPieces = {
    val all = if (tail.isEmpty) more else tail ::: more
    if (all.isEmpty) this
    else if (store != null && stored == store.count) new MdPieces(store, store.put(stored, all), Nil)
    else {
      val fresh = new PieceStore(new Array[MdInline](math.max(16, stored + MdPieces.length(all))), 0)
      var i = 0
      while (i < stored) {
        fresh.items(i) = store.items(i)
        i += 1
      }
      fresh.count = stored
      new MdPieces(fresh, fresh.put(stored, all), Nil)
    }
  }

  override def equals(other: Any): Boolean = other match {
    case o: MdPieces =>
      (o eq this) || (o.size == size && {
        // (those in the same place of the same store are the same pieces)
        val from = if (store != null && (o.store eq store)) math.min(o.stored, stored) else 0
        val a = walk(from)
        val b = o.walk(from)
        var same = true
        while (same && a.more) {
          val x = a.next()
          val y = b.next()
          same = (x eq y) || x == y
        }
        same
      })
    case _ => false
  }

  override def hashCode: Int = {
    var h = 7
    val w = walk(0)
    while (w.more) h = 31 * h + w.next().hashCode
    h
  }

  override def toString: String = toList.toString
}

object MdPieces {
  /** No pieces. */
  val empty: MdPieces = new MdPieces(null, 0, Nil)

  /** `pieces`, as they are (none copied). */
  def apply(pieces: List[MdInline]): MdPieces = if (pieces.isEmpty) empty else new MdPieces(null, 0, pieces)

  private[markdown] def length(l: List[MdInline]): Int = {
    var n = 0
    var rest = l
    while (rest.nonEmpty) {
      n += 1
      rest = rest.tail
    }
    n
  }
}
