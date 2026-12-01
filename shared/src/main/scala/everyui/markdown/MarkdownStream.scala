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
  // the last block's words as they were parsed, where it is a paragraph; else null
  private var paragraph: String = null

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
      val appended = text.startsWith(source)
      val changed = if (appended) source.length else common(source, text)
      var k = 0
      while (k + 1 < offsets.size && offsets(k + 1) <= changed) k += 1
      val from = if (parsed.isEmpty) 0 else if (appended) k else math.max(0, k - 1)
      val kept = parsed.take(from)
      val start = if (from < offsets.size) offsets(from) else 0
      val lines = Markdown.lines(text.substring(start))
      val run = BlockParser.parse(lines.lines)
      val before = Markdown.references(kept.toList, Map.empty)
      val now = Markdown.references(run.blocks.toList, before)
      source = text
      paragraph = null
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
        refs = now
        val last = run.blocks.size - 1
        parsed = kept ++ run.blocks.indices.map(i => if (i == last) resolveLast(run.blocks(i), now)
          else Markdown.resolve(run.blocks(i), now))
        offsets = offsets.take(from) ++ run.starts.map(i => start + lines.starts(i))
        from
      }
    }

  // only the last line of a paragraph that ends the text grown, by words with no line break in them (a token streaming
  // in): that line parsed alone and put after the paragraph's lines before it, rather than the whole paragraph parsed
  // again, where alone it is still a paragraph's line and could not make what is before it anything else (a heading's
  // underline) nor be the start of something (a definition's label is the paragraph's first line). Whether it was.
  private def lineGrew(text: String): Boolean = paragraph != null && source.nonEmpty && offsets.nonEmpty &&
    text.length > source.length && source.charAt(source.length - 1) != '\n' && text.startsWith(source) &&
    text.indexOf("\n", source.length) < 0 && !paragraph.startsWith("[") && {
      val at = source.lastIndexOf("\n") + 1
      val before = paragraph.lastIndexOf("\n")
      before >= 0 && at > offsets.last && {
        val run = BlockParser.parse(Markdown.lines(text.substring(at)).lines)
        run.blocks.size == 1 && (run.blocks.head match {
          case MdBlock.Paragraph(List(MdInline.Pending(line))) if !MarkdownStream.ruled(line) =>
            source = text
            parsed = parsed.init :+ resolveLast(MdBlock.Paragraph(List(MdInline.Pending(
              paragraph.substring(0, before + 1) + line))), refs)
            true
          case _ => false
        })
      }
    }

  // the last block, its words parsed: a paragraph's only from its last settled line end, where it goes on from there (an
  // answer streaming in a line at a time costs its last lines, not all of it)
  private def resolveLast(block: MdBlock, refs: Map[String, MdReference]): MdBlock = block match {
    case MdBlock.Paragraph(List(MdInline.Pending(source))) =>
      val (inlines, next) = Inlines.resume(source, refs, mark)
      mark = next
      paragraph = source
      MdBlock.Paragraph(inlines)
    case other =>
      mark = InlineMark.none
      paragraph = null
      Markdown.resolve(other, refs)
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
  /** Whether `line` is made only of what a heading's underline or a table's delimiter row is (`=`, `-`, `|`, `:`, spaces
    * and tabs): a line that could make the paragraph before it something else. */
  def ruled(line: String): Boolean = {
    var k = 0
    while (k < line.length && "|-:= \t".indexOf(line.charAt(k).toString) >= 0) k += 1
    k == line.length
  }
}
