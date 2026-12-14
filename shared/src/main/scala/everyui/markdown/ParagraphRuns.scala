package everyui.markdown

/** A paragraph's lines as runs (`MarkdownRuns.parts`), kept from one change of its words to the next: where the words
  * only went on after a line break they had at the top (an answer streaming in, its pieces before it the same), the
  * lines up to that break are kept as they were and only those after it made, so a token costs its own line however
  * many came before it. Anything else (other words before it, the look of the runs or the mentions changed) makes all of
  * them again. The pieces are read where they are (`MdPieces`, by index), only those of the lines made taken out as a
  * list. */
private[markdown] final class ParagraphRuns(points: Double, weight: Int, breaks: Boolean, code: String = "") {
  private var content: MdPieces = null
  private var look: RunsLook = null
  private var mentions: Set[String] = Set.empty
  private var pressable = false
  // how many of its pieces lead up to and take in its last line break at the top, and the lines they make
  private var settledCount = 0
  private var settled: Vector[MdPart] = Vector.empty
  // how many underlines are open after the settled lines (a `<u>` whose `</u>` is still to come): the lines after them
  // start underlined
  private var settledUnder = 0
  // the lines last given
  private var made: Vector[MdPart] = Vector.empty

  /** The lines of `now`, the runs looking as `l` has them, with `names` drawn as mentions (pressed where `presses`). */
  def apply(now: MdPieces, l: RunsLook, names: Set[String], presses: Boolean): Vector[MdPart] = {
    var n = 0
    if (content != null && (l eq look) && names == mentions && presses == pressable) {
      // (those stored in the same place of the same store are the same pieces, as the paragraph grew)
      if ((now.store ne null) && (now.store eq content.store)) n = math.min(settledCount, math.min(now.stored, content.stored))
      if (n < settledCount) {
        val a = content.walk(n)
        val b = now.walk(n)
        while (n < settledCount && a.more && b.more && (a.next() eq b.next())) n += 1
      }
    }
    if (n < settledCount) {
      settledCount = 0
      settled = Vector.empty
      settledUnder = 0
    }
    content = now
    look = l
    mentions = names
    pressable = presses
    // the lines up to the last line break of what is left settled too
    val last = ParagraphRuns.lastBreak(now, settledCount, breaks)
    if (last >= 0) {
      // (each the line it was where it is the same, as the line ended by the break was a token ago: what follows the
      // lines by what they are, the probes measuring them and the lines drawn, finds it the same at once)
      val settling = now.slice(settledCount, last + 1)
      MarkdownRuns.parts(settling, points, weight, breaks, names, presses, l, code, settledUnder).foreach { p =>
        val j = settled.size
        settled = settled :+ (if (j < made.size && made(j) == p) made(j) else p)
      }
      settledUnder = MarkdownRuns.underlinedAfter(settling, settledUnder)
      settledCount = last + 1
    }
    // (the lines after them added one at a time: a builder for them all cost more than the line)
    var out = settled
    var after = if (settledCount >= now.size) Nil
      else MarkdownRuns.parts(now.slice(settledCount, now.size), points, weight, breaks, names, presses, l, code,
        settledUnder)
    while (after.nonEmpty) {
      out = out :+ after.head
      after = after.tail
    }
    made = out
    out
  }
}

private[markdown] object ParagraphRuns {
  /** Where in `pieces`, from `from`, the last line break at the top is (a hard break, or a soft one where `breaks`), -1
    * where there is none. */
  def lastBreak(pieces: MdPieces, from: Int, breaks: Boolean): Int = {
    val w = pieces.walk(from)
    var last = -1
    while (w.more) {
      val i = w.place
      w.next() match {
        case MdInline.HardBreak => last = i
        case MdInline.SoftBreak if breaks => last = i
        case _ => ()
      }
    }
    last
  }
}
