package everyui.markdown

/** A Markdown document whose text changes, most often by growing at its end (an answer streaming in), parsed again
  * only from where the change could reach: from the last block for text added at the end (a paragraph running on, a
  * fence still open, a list gaining an item), from the block before the change for any other edit. The blocks before
  * that are kept as they were, the same objects, so what shows them need not be made again. Where the change brings
  * a new link reference definition, everything is parsed again, since a link anywhere may use it.
  *
  * {{{
  *   val doc = new MarkdownStream
  *   doc.update("# Title\n\nSome wor")
  *   val from = doc.update("# Title\n\nSome words.")   // 1: the heading is kept
  *   doc.blocks
  * }}} */
class MarkdownStream {
  private var source: String = ""
  private var parsed: Vector[MdBlock] = Vector.empty
  private var offsets: Vector[Int] = Vector.empty
  private var refs: Map[String, MdReference] = Map.empty
  // where the last block's words were parsed up to, where it is a paragraph (`Inlines.resume`)
  private var mark: InlineMark = InlineMark.none
  // the last block's lines before its last (each ended by its line break), where it is a paragraph, kept apart from
  // its last so that a token growing that line copies nothing before it; else null
  private var head: String = null

  /** The document's blocks, as the text last given has them. */
  def blocks: Vector[MdBlock] = parsed

  /** The text last given. */
  def text: String = source

  /** Take `text` as the document now: the index of the first block that may differ from before (every block before
    * it is the one that was there). */
  def update(text: String): Int =
    if (text == source) parsed.size
    else if (lineGrew(text)) parsed.size - 1
    else {
      val appended = Inlines.at(text, source, 0)
      val source0 = source.length
      val changed = if (appended) source.length else common(source, text)
      var k = 0
      while (k + 1 < offsets.size && offsets(k + 1) <= changed) k += 1
      val from = if (parsed.isEmpty) 0 else if (appended) k else math.max(0, k - 1)
      val kept = parsed.take(from)
      val start = if (from < offsets.size) offsets(from) else 0
      val lines = Markdown.lines(text.substring(start))
      val run = BlockParser.parse(lines.lines)
      // (none where the text had none: the blocks kept are some of those it had, not read again for them at every block)
      val before = if (refs.isEmpty) refs else Markdown.references(kept.toList, Map.empty)
      val now = Markdown.references(run.blocks.toList, before)
      source = text
      head = null
      if (now != refs && from > 0) {
        // a new definition may change a link in any block: all of it again
        refs = Map.empty
        parsed = Vector.empty
        offsets = Vector.empty
        source = ""
        update(text)
        0
      }
      else {
        // the paragraph that was last kept as it was where only new blocks came after it, its lines the same (an
        // answer going on to a new paragraph): its words not parsed again
        val was = parsed
        val same = appended && from == was.size - 1 && run.blocks.size > 1 && ((now eq refs) || now == refs) &&
          MarkdownStream.paragraph(was(from)) && MarkdownStream.paragraph(run.blocks.head) &&
          MarkdownStream.blank(text, source0, start + lines.starts(run.starts(1)))
        refs = now
        val last = run.blocks.size - 1
        parsed = kept ++ run.blocks.indices.map(i => if (i == 0 && same) was(from)
          else if (i == last) resolveLast(run.blocks(i), now)
          else Markdown.resolve(run.blocks(i), now))
        offsets = offsets.take(from) ++ run.starts.map(i => start + lines.starts(i))
        from
      }
    }

  // only the last line of a paragraph that ends the text grown, by words with no line break in them (a token streaming
  // in): that line parsed alone and put after the paragraph's lines before it, rather than the paragraph parsed again,
  // where alone it is still a paragraph's line and could not make what is before it anything else (a heading's
  // underline) nor be the start of something (a definition's label is the paragraph's first line). Whether it was.
  private def lineGrew(text: String): Boolean = head != null && source.nonEmpty && offsets.nonEmpty &&
    text.length > source.length && source.charAt(source.length - 1) != '\n' && Inlines.at(text, source, 0) &&
    Inlines.find(text, '\n', source.length) < 0 && !MarkdownStream.bracketed(head) && {
      val at = Inlines.findLast(source, '\n') + 1
      at >= offsets.last && {
        val run = BlockParser.parse(Markdown.lines(text.substring(at)).lines)
        run.blocks.size == 1 && (MarkdownStream.pending(run.blocks.head) match {
          case last if last != null && !MarkdownStream.ruled(last) && !(head.isEmpty && MarkdownStream.bracketed(last)) =>
            source = text
            parsed = parsed.init :+ words(head, last, refs)
            true
          case _ => false
        })
      }
    }

  // the last block, its words parsed: a paragraph's only from its last settled line end, where it goes on from there (an
  // answer streaming in a line at a time costs its last lines, not all of it)
  private def resolveLast(block: MdBlock, refs: Map[String, MdReference]): MdBlock = MarkdownStream.pending(block) match {
    case null =>
      mark = InlineMark.none
      head = null
      Markdown.resolve(block, refs)
    case source =>
      val k = Inlines.findLast(source, '\n') + 1
      words(source.substring(0, k), if (k == 0) source else source.substring(k), refs)
  }

  // a paragraph of lines `before` (each ended by its line break) then `last`, its words parsed from the mark on
  private def words(before: String, last: String, refs: Map[String, MdReference]): MdBlock = {
    val (inlines, next) = Inlines.resume(before, last, refs, mark)
    mark = next
    head = before
    new MdBlock.Paragraph(inlines)
  }

  /** How many characters `a` and `b` start with in common. */
  private def common(a: String, b: String): Int = {
    var k = 0
    val n = math.min(a.length, b.length)
    while (k < n && a.charAt(k) == b.charAt(k)) k += 1
    k
  }
}

object MarkdownStream {
  /** Whether `block` is a paragraph. */
  def paragraph(block: MdBlock): Boolean = block.isInstanceOf[MdBlock.Paragraph]

  /** The source of `block` where it is a paragraph not parsed into pieces yet (one `MdInline.Pending`), else null. */
  def pending(block: MdBlock): String = block match {
    case p: MdBlock.Paragraph if p.pieces.size == 1 => p.pieces.head match {
      case MdInline.Pending(source) => source
      case _ => null
    }
    case _ => null
  }

  /** Whether `text` from `from` to `until` is blank (line breaks, spaces and tabs), and `from` not past `until`: what
    * came after a paragraph added nothing to it. */
  def blank(text: String, from: Int, until: Int): Boolean = from <= until && {
    var k = from
    while (k < until && " \t\r\n".indexOf(text.charAt(k)) >= 0) k += 1
    k == until
  }

  /** Whether `line` starts with a bracket, as a link reference definition's label does. */
  def bracketed(line: String): Boolean = line.nonEmpty && line.charAt(0) == '['

  /** Whether `line` is made only of what a heading's underline or a table's delimiter row is (`=`, `-`, `|`, `:`, spaces
    * and tabs): a line that could make the paragraph before it something else. */
  def ruled(line: String): Boolean = {
    var k = 0
    while (k < line.length && "|-:= \t".indexOf(line.charAt(k)) >= 0) k += 1
    k == line.length
  }
}
