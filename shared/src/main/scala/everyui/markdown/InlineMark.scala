package everyui.markdown

/** Where a paragraph's words were last parsed up to a settled line end (`Inlines.resume`): the source they were in (its
  * lines before the last, `head`, then its last, `line`: kept as given, never joined), how far into it the settled part
  * goes, the pieces it made, and the references it was parsed with. Words that go on from the same start are parsed
  * only from there. */
private[markdown] final class InlineMark(head: String, line: String, val at: Int, val pieces: MdPieces,
                                         val refs: Map[String, MdReference]) {
  /** Whether `a` then `b` begin with the first `n` characters of its source (both at least as long). */
  def begins(a: String, b: String, n: Int): Boolean = a.length + b.length >= n && head.length + line.length >= n && {
    var k = 0
    while (k < n && InlineMark.charAt(a, b, k) == InlineMark.charAt(head, line, k)) k += 1
    k == n
  }
}

private[markdown] object InlineMark {
  /** Nothing parsed yet. */
  val none: InlineMark = new InlineMark("", "", 0, MdPieces.empty, Map.empty)

  // character `k` of `a` then `b`
  private def charAt(a: String, b: String, k: Int): Char = if (k < a.length) a.charAt(k) else b.charAt(k - a.length)
}
