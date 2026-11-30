package everyui.markdown

/** A block of a `MarkdownView` as the providers of its actions see it (`MarkdownView.blockActions`): what it is
  * (`kind`), the blocks it is inside, nearest first (`within`: a quote in a quote has `List(BlockKind.Quote)`), and,
  * read as an action runs, so that a block still streaming in gives what it holds by then, its parsed Markdown
  * (`block`) and its words as plain prose (`plain`, as Copy message's text is: `MarkdownPlain`, the marks of bold,
  * slant and code gone, a quote's `>` gone and a quote in it its words, a list's items "- ", code its lines). */
final class MarkdownBlock(val kind: BlockKind, val within: List[BlockKind], current: () => MdBlock,
                          breaks: Boolean) {
  /** The block as it is now. */
  def block: MdBlock = current()

  /** Its words as plain prose, as they are now. */
  def plain: String = MarkdownPlain.blocks(List(block), breaks)

  /** Whether it is inside a block of `k`. */
  def inside(k: BlockKind): Boolean = within.contains(k)
}

object MarkdownBlock {
  /** What `block` is, where it can have actions. */
  def kindOf(block: MdBlock): Option[BlockKind] = block match {
    case MdBlock.Paragraph(_) => Some(BlockKind.Paragraph)
    case MdBlock.Heading(_, _) => Some(BlockKind.Heading)
    case MdBlock.CodeBlock(_, _, _) => Some(BlockKind.Code)
    case MdBlock.Quote(_) => Some(BlockKind.Quote)
    case MdBlock.BulletList(_, _, _, _) => Some(BlockKind.List)
    case MdBlock.TableBlock(_, _, _) => Some(BlockKind.Table)
    case MdBlock.Html(_) => Some(BlockKind.Html)
    case _ => None
  }
}
