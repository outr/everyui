package everyui.markdown

import everyui.component.Component
import everyui.seam.Part

/** What every `MarkdownView` draws for each kind of block, a `Part` each, handed the block (`MarkdownPart`): EveryUI's
  * own view by default (`MarkdownPart.own`), replaced (`render`) or decorated (`decorate`) by the app. A block drawn
  * otherwise than EveryUI's is made again as its words stream in, rather than changed in place; one whose part is as
  * EveryUI made it costs nothing more.
  * {{{
  *   Markdown.parts.rule.render @= (p => new Divider(p.width()))
  *   Markdown.parts.heading.decorate("anchor") { (p, drawn) => Anchored(drawn, p.block) }
  * }}} */
final class MarkdownParts {
  val paragraph: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val heading: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val code: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val quote: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val list: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val table: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val rule: Part[MarkdownPart] = new Part(MarkdownParts.own)
  val html: Part[MarkdownPart] = new Part(MarkdownParts.own)

  /** The part that draws `block`, where it is one of these kinds (link definitions show nothing and have none). */
  def of(block: MdBlock): Option[Part[MarkdownPart]] = block match {
    case _: MdBlock.Paragraph => Some(paragraph)
    case _: MdBlock.Heading => Some(heading)
    case _: MdBlock.CodeBlock => Some(code)
    case _: MdBlock.Quote => Some(quote)
    case _: MdBlock.BulletList => Some(list)
    case _: MdBlock.TableBlock => Some(table)
    case MdBlock.Rule => Some(rule)
    case _: MdBlock.Html => Some(html)
    case _ => None
  }
}

object MarkdownParts {
  /** EveryUI's own drawing of a block: every part's default `render`. */
  val own: MarkdownPart => Component = p => p.own()

  /** Whether `part` is as EveryUI made it: its own drawing, nothing decorating it. */
  def plain(part: Part[MarkdownPart]): Boolean = part.all.isEmpty && (part.render() eq own)
}
