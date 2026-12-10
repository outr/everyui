package everyui.markdown

import everyui.seam.{Actions, Placement}

/** Markdown, parsed: CommonMark's blocks and inlines, with GFM's tables, strikethrough, task lists and bare links. Raw
  * HTML is kept as the text it is (`MdBlock.Html`, and `<` in a paragraph as a `<`), never rendered.
  *
  * {{{
  *   Markdown.parse("# Title\n\nSome *words*.") ==
  *     List(MdBlock.Heading(1, List(MdInline.Text("Title"))),
  *       MdBlock.Paragraph(List(MdInline.Text("Some "), MdInline.Emphasis(List(MdInline.Text("words"))), MdInline.Text("."))))
  * }}}
  *
  * A document that grows (an answer streaming in) is parsed again only from its last block by `MarkdownStream`. */
object Markdown {
  /** What can be done to a block of every `MarkdownView` from the buttons in its corner (`BlockAction`, drawn by
    * `BlockActionBar`): providers in order, each handed a block (`MarkdownBlock`: what it is, what it is in, its
    * Markdown and its words) and giving it none or more `Action`s. EveryUI's own are "copy.code", a code block's Copy
    * (`BlockAction.copyCode`), and "copy.quote", a quote's Copy quote (`BlockAction.copyQuote`); a view follows these
    * until given its own (`MarkdownView.actions`). Changed, the blocks drawn from then on follow it.
    * `MarkdownView.blockActions` is the same list as functions, as it was first given. A block has no menu, so every
    * one is a button in its corner, whatever its placement (`Placement`: the nearest place a part has).
    * {{{
    *   Markdown.blockActions.add(ActionProvider("run", b => b.block match {
    *     case MdBlock.CodeBlock("scala", code, true) => List(Action.now("run", "Run")(() => repl.run(code)))
    *     case _ => Nil
    *   }))
    *   Markdown.blockActions.remove("copy.quote")
    * }}} */
  val blockActions: Actions[MarkdownBlock] =
    new Actions(List(BlockAction.codeProvider, BlockAction.quoteProvider), Placement.Hover)

  /** How a fenced code block is drawn, by its language (the fence's first word, as it is written: "mermaid"), where the
    * app draws one itself (`Fence`: its code, followed as it streams in, and its width): a diagram, a chart, a terminal
    * of its own. None by default, and a language registered nowhere is drawn as EveryUI draws code (`CodeBlockView`).
    * A block drawn so keeps its actions (`blockActions`: a code block's Copy) in its corner, as a paragraph does. What
    * it is as plain text (`MarkdownPlain`: a screen reader's, speech's and a copy's words) is its code, or what the
    * app's `spoken` makes of it ("Bar chart: Revenue by region, 3 months").
    * {{{
    *   val undo = Markdown.blocks.register("mermaid")(f => new Diagram(f.code, f.width))
    *   Markdown.blocks.register("chart", spoken = code => Charts.summary(code))(f => new ChartView(f.code, f.width))
    * }}} */
  val blocks: FenceBlocks = new FenceBlocks

  /** What every view draws for each kind of block (`MarkdownParts`): EveryUI's own until the app replaces or decorates
    * one. */
  val parts: MarkdownParts = new MarkdownParts

  /** The blocks of `text`. */
  def parse(text: String): List[MdBlock] = {
    val run = BlockParser.parse(lines(text).lines)
    val refs = references(run.blocks.toList, Map.empty)
    run.blocks.toList.map(b => resolve(b, refs))
  }

  /** `text`'s lines (`\r\n` and `\r` ends as well as `\n`), the tabs in their indentation made spaces to the next
    * stop of four, and where each starts in `text`. */
  def lines(text: String): MdLines = {
    var out: Vector[String] = Vector.empty
    var starts: Vector[Int] = Vector.empty
    var at = 0
    var going = true
    while (going) {
      val end = Inlines.find(text, '\n', at)
      val line = if (end < 0) text.substring(at) else text.substring(at, end)
      starts = starts :+ at
      val ends = line.nonEmpty && line.charAt(line.length - 1) == '\r'
      out = out :+ expand(if (ends) line.substring(0, line.length - 1) else line)
      if (end < 0) going = false else at = end + 1
    }
    MdLines(out, starts)
  }

  /** `line` with the tabs among its leading spaces made spaces, to the next multiple of four. */
  private def expand(line: String): String =
    if (Inlines.find(line, '\t', 0) < 0) line
    else {
      var out = ""
      var k = 0
      var lead = true
      while (lead && k < line.length) {
        val c = line.charAt(k)
        if (c == '\t') {
          out = out + " "
          while (out.length % 4 != 0) out = out + " "
        }
        else if (c == ' ' || c == '>') out = out + c
        else lead = false
        if (lead) k += 1
      }
      out = out + line.substring(k)
      out
    }

  /** The link reference definitions in `blocks`, quotes and lists too, added to `found` (the first of a label wins). */
  def references(blocks: List[MdBlock], found: Map[String, MdReference]): Map[String, MdReference] = {
    var refs = found
    blocks.foreach {
      case MdBlock.Definitions(links) => links.foreach(r => if (!refs.contains(r.label)) refs = refs + (r.label -> r))
      case MdBlock.Quote(inner) => refs = references(inner, refs)
      case MdBlock.BulletList(_, _, _, items) => items.foreach(i => refs = references(i.blocks, refs))
      case _ => ()
    }
    refs
  }

  /** `block` with the words of its paragraphs, headings and cells parsed, references resolved by `refs`. */
  def resolve(block: MdBlock, refs: Map[String, MdReference]): MdBlock = block match {
    case MdBlock.ParagraphList(content) => MdBlock.Paragraph(inlines(content, refs))
    case MdBlock.Heading(level, content) => MdBlock.Heading(level, inlines(content, refs))
    case MdBlock.Quote(inner) => MdBlock.Quote(inner.map(b => resolve(b, refs)))
    case MdBlock.BulletList(ordered, start, tight, items) =>
      MdBlock.BulletList(ordered, start, tight, items.map(i => MdItem(i.blocks.map(b => resolve(b, refs)), i.task)))
    case MdBlock.TableBlock(align, header, rows) =>
      MdBlock.TableBlock(align, header.map(c => inlines(c, refs)), rows.map(r => r.map(c => inlines(c, refs))))
    case other => other
  }

  private def inlines(content: List[MdInline], refs: Map[String, MdReference]): List[MdInline] =
    content.flatMap {
      case MdInline.Pending(source) => Inlines.parse(source, refs)
      case other => List(other)
    }
}
