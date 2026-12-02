package everyui.markdown

import everyui.component.types.TextAlign

/** A block of a parsed Markdown document: a paragraph, a heading, code, a quote, a list, a table, a rule. */
sealed trait MdBlock

object MdBlock {
  /** Words, as their pieces (`pieces`): a `MdPieces`, which a paragraph growing at its end (an answer streaming in)
    * shares with the one before it, where a `List` of them was copied whole at every token. `content`, and matching
    * `Paragraph(content)`, still give the pieces as a `List` (made once), and are deprecated: read `pieces`, or match
    * `p: MdBlock.Paragraph`. */
  final class Paragraph(val pieces: MdPieces) extends MdBlock with Product with Serializable {
    /** The pieces as a `List`. */
    @deprecated("read `pieces` (an MdPieces, by index or `toList`), which shares a growing paragraph's pieces", "0.1.80")
    def content: List[MdInline] = pieces.toList

    override def canEqual(that: Any): Boolean = that.isInstanceOf[Paragraph]
    override def productArity: Int = 1
    override def productElement(n: Int): Any = if (n == 0) pieces.toList else throw new IllegalArgumentException("no element " + n.toString)
    override def productPrefix: String = "Paragraph"

    override def equals(other: Any): Boolean = other match {
      case p: Paragraph => (p eq this) || p.pieces == pieces
      case _ => false
    }
    override def hashCode: Int = 31 * 17 + pieces.hashCode
    override def toString: String = "Paragraph(" + pieces.toList.toString + ")"
  }

  object Paragraph {
    def apply(content: List[MdInline]): Paragraph = new Paragraph(MdPieces(content))

    /** `Paragraph(content)` matched: its pieces as a `List`, made once. */
    @deprecated("match `p: MdBlock.Paragraph` and read `p.pieces`, which a growing paragraph shares", "0.1.80")
    def unapply(p: Paragraph): Some[List[MdInline]] = Some(p.pieces.toList)
  }
  /** A paragraph's pieces as a `List`, matched where they are wanted so (`MdBlock.ParagraphList(content)`), as
    * `Paragraph(content)` was. */
  private[everyui] object ParagraphList {
    def unapply(p: Paragraph): Some[List[MdInline]] = Some(p.pieces.toList)
  }
  /** `# Title` to `###### Title`, or a line underlined with `===` (1) or `---` (2). */
  case class Heading(level: Int, content: List[MdInline]) extends MdBlock
  /** Fenced (with its `language`, the fence's first word) or indented code. `closed` is false for a fence that has
    * not ended yet, as while an answer streams in: the code so far. */
  case class CodeBlock(language: String, code: String, closed: Boolean = true) extends MdBlock
  /** `> ...`: blocks quoted. */
  case class Quote(blocks: List[MdBlock]) extends MdBlock
  /** A list, numbered from `start` when `ordered`; `tight` when its items are not set apart by blank lines. */
  case class BulletList(ordered: Boolean, start: Int, tight: Boolean, items: List[MdItem]) extends MdBlock
  /** `---`, `***` or `___`: a line across. */
  case object Rule extends MdBlock
  /** A table: its columns' alignment, its header's cells and its rows' cells. */
  case class TableBlock(align: List[TextAlign], header: List[List[MdInline]], rows: List[List[List[MdInline]]])
    extends MdBlock
  /** Raw HTML, which is shown as the text it is, never rendered. */
  case class Html(source: String) extends MdBlock
  /** Link reference definitions (`[label]: href "title"`), which show nothing: lower-cased labels to their links. */
  case class Definitions(links: List[MdReference]) extends MdBlock
}
