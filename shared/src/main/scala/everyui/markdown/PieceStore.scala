package everyui.markdown

/** The pieces a paragraph's words were parsed into up to a settled line end (`Inlines.resume`), kept in one array that
  * the next settled line goes on the end of, in place: each `MdPieces` reads its first so many and no more, and those
  * are never written again, so the pieces a token before handed out are as they were. Only the newest (`count` long)
  * is added to in place; adding to an older one copies its pieces into a store of its own. */
private[markdown] final class PieceStore(var items: Array[MdInline], var count: Int) {
  /** `n` (at most `count`) of these pieces then `more`: in place where `n` is all of them, else in a new store. The
    * new length. */
  def put(n: Int, more: List[MdInline]): Int = synchronized {
    var rest = more
    var added = 0
    while (rest.nonEmpty) {
      added += 1
      rest = rest.tail
    }
    val needed = n + added
    if (needed > items.length) {
      val bigger = new Array[MdInline](math.max(needed, items.length + items.length / 2 + 8))
      var i = 0
      while (i < n) {
        bigger(i) = items(i)
        i += 1
      }
      items = bigger
    }
    rest = more
    var at = n
    while (rest.nonEmpty) {
      items(at) = rest.head
      at += 1
      rest = rest.tail
    }
    count = needed
    needed
  }
}
