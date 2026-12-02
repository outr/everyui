package everyui.markdown

/** A walk of a paragraph's pieces (`MdPieces.walk`) in order from `from`: those stored by their place, then down its
  * tail, each at once, where reading the tail by index walks it from its start each time. */
final class PieceWalk(pieces: MdPieces, from: Int) {
  private var at: Int = math.max(0, from)
  private var rest: List[MdInline] = {
    var r = pieces.tail
    var k = at - pieces.stored
    while (k > 0 && r.nonEmpty) {
      r = r.tail
      k -= 1
    }
    r
  }

  /** Whether there is another piece. */
  def more: Boolean = at < pieces.size

  /** The place of the next piece. */
  def place: Int = at

  /** The next piece. */
  def next(): MdInline = {
    val p = if (at < pieces.stored) pieces.store.items(at)
      else {
        val h = rest.head
        rest = rest.tail
        h
      }
    at += 1
    p
  }
}
