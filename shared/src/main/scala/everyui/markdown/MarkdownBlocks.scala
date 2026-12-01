package everyui.markdown

import everyui.component.{Component, Container}
import everyui.theme.Theme
import reactify.*

/** The component that draws each kind of block (`MarkdownView`), and whether one already drawn can take a block's new
  * content in place. */
private[markdown] object MarkdownBlocks {
  /** `block` drawn `width` wide; `depth` is how deep in lists it is. A block given actions
    * (`MarkdownView.blockActions`) has them: a code block and a quote in their own corners, any other framed with them
    * (`BlockFrame`). */
  def make(block: MdBlock, ctx: MarkdownContext, width: => Double, depth: Int = 0): Component = block match {
    case MdBlock.CodeBlock(_, _, _) | MdBlock.Quote(_) | MdBlock.Rule | MdBlock.Definitions(_) =>
      plain(block, ctx, width, depth)
    case _ =>
      // one without actions (a plain message's words) is drawn as it is, keeping nothing for them
      val now = Var(block)
      val actions = MarkdownBlocks.actions(MarkdownBlock.kindOf(block).get, ctx, () => now.get)
      if (actions.isEmpty) plain(block, ctx, width, depth)
      else new BlockFrame(actions, now, w => plain(block, ctx, w(), depth), width, ctx.rightToLeft(List(block)))
  }

  // `block` drawn as it is, with what it is when copied
  private def plain(block: MdBlock, ctx: MarkdownContext, width: => Double, depth: Int): Component = {
    val view = drawn(block, ctx, width, depth)
    view.copyAs @= copyAs(block)
    view
  }

  /** The actions the providers of `ctx` (`MarkdownView.blockActions`) give a block of `kind`, in their order, the block
    * read through `current` as they run. */
  def actions(kind: BlockKind, ctx: MarkdownContext, current: () => MdBlock): List[BlockAction] = {
    val providers = ctx.blockActions()
    if (providers.isEmpty) Nil
    else {
      val b = new MarkdownBlock(kind, ctx.within, current, ctx.breaks)
      providers.flatMap(p => p(b))
    }
  }

  /** What `block` is when words selected across it are copied (`Component.copyAs`). */
  def copyAs(block: MdBlock): String = block match {
    case MdBlock.Paragraph(_) => "p"
    case MdBlock.Heading(level, _) => "h" + math.max(1, math.min(6, level)).toString
    case MdBlock.CodeBlock(_, _, _) | MdBlock.Html(_) => "pre"
    case MdBlock.Quote(_) => "blockquote"
    case MdBlock.BulletList(ordered, start, _, _) =>
      if (!ordered) "ul" else if (start == 1) "ol" else "ol " + start.toString
    case MdBlock.Rule => "hr"
    case MdBlock.TableBlock(_, _, _) => ""
    case MdBlock.Definitions(_) => "none"
  }

  private def drawn(block: MdBlock, ctx: MarkdownContext, width: => Double, depth: Int): Component = block match {
    case MdBlock.Paragraph(content) => new ParagraphView(content, ctx, width, ctx.style.points)
    case MdBlock.Heading(level, content) =>
      val heading = new ParagraphView(content, ctx, width, ctx.style.heading(level), 700)
      heading.semantics @= everyui.component.types.Semantics.heading(level)
      heading
    case MdBlock.CodeBlock(language, code, _) => new CodeBlockView(language, code, ctx, width)
    case MdBlock.Quote(blocks) => new QuoteView(blocks, ctx, width, depth)
    case list: MdBlock.BulletList => new ListView(list, ctx, width, depth)
    case table: MdBlock.TableBlock =>
      if (ctx.richTables()) everyui.render.TableAccess.markdown(table, ctx, width) else new TableView(table, ctx, width)
    case MdBlock.Rule => new Container {
      size.width := width
      size.height @= 1.0
      backgroundColor := Theme.border()
    }
    case MdBlock.Html(source) =>
      // shown as the text it is, never rendered
      val lines = source.split("\n").toList
      new ParagraphView(lines.flatMap(l => List(MdInline.HardBreak, MdInline.CodeSpan(l))).drop(1), ctx.copy(quiet = true),
        width, ctx.style.points, markable = false)
    case MdBlock.Definitions(_) => new Container
  }

  /** How wide `view` would be drawn on its own, read where it can change (see `MarkdownView.natural`): a paragraph, a
    * list or a quote by their words, a block that shows nothing as nothing, and anything else (code, a table, a rule)
    * none, as it takes all the width it is given. */
  def natural(view: Component): Option[Double] = view match {
    case f: BlockFrame => f.natural()
    case p: ParagraphView => p.natural()
    case l: ListView => l.natural()
    case q: QuoteView => q.natural()
    case c: Container if c.children().isEmpty && c.size.height() <= 0.0 => Some(0.0)
    case _ => None
  }

  /** The widest of `widths`, or none where any of them takes all the width there is. */
  def widest(widths: Seq[Option[Double]]): Option[Double] =
    if (widths.exists(_.isEmpty)) None else Some(widths.foldLeft(0.0)((w, o) => math.max(w, o.getOrElse(0.0))))

  /** Which way the first letter with a direction of `blocks`' words reads (`Bidi.firstStrong` of `words`), read only as
    * far as that letter: none where none has one. */
  def lean(blocks: List[MdBlock]): Option[Boolean] = {
    var found: Option[Boolean] = None
    var rest = blocks
    while (found.isEmpty && rest.nonEmpty) {
      found = rest.head match {
        case MdBlock.Paragraph(content) => everyui.text.Bidi.firstStrong(MdInline.plain(content))
        case MdBlock.Heading(_, content) => everyui.text.Bidi.firstStrong(MdInline.plain(content))
        case MdBlock.Quote(inside) => lean(inside)
        case MdBlock.BulletList(_, _, _, items) => lean(items.flatMap(_.blocks))
        case MdBlock.TableBlock(_, header, _) => lean(header.map(c => MdBlock.Paragraph(c)))
        case _ => None
      }
      rest = rest.tail
    }
    found
  }

  /** The words of `blocks`, as plain text, for which way they read. */
  def words(blocks: List[MdBlock]): String = blocks.map {
    case MdBlock.Paragraph(content) => MdInline.plain(content)
    case MdBlock.Heading(_, content) => MdInline.plain(content)
    case MdBlock.Quote(inside) => words(inside)
    case MdBlock.BulletList(_, _, _, items) => items.map(i => words(i.blocks)).mkString(" ")
    case MdBlock.TableBlock(_, header, _) => header.map(MdInline.plain).mkString(" ")
    case _ => ""
  }.mkString(" ")

  /** `into`'s blocks, drawn for `was`, brought to `now`: those before `from` kept as they are, each after it kept where
    * its block is the same or it takes the new one in place (`update`), else made again (`make`), and those past the
    * end taken apart. Its children are written only where one of them changed, so a block that grows in place (an
    * answer streaming in) lays out nothing around it but what its new size moves. */
  def follow(into: Container, was: Vector[MdBlock], now: Vector[MdBlock], from: Int, make: MdBlock => Component): Unit = {
    val views = into.children()
    var kept: Vector[Component] = views.take(from)
    var gone: Vector[Component] = Vector.empty
    var i = from
    while (i < now.size) {
      val view = if (i < was.size && i < views.size) Some(views(i)) else None
      if (view.nonEmpty && (was(i) == now(i) || update(view.get, was(i), now(i)))) kept = kept :+ view.get
      else {
        view.foreach(v => gone = gone :+ v)
        kept = kept :+ make(now(i))
      }
      i += 1
    }
    var j = math.max(now.size, from)
    while (j < views.size) {
      gone = gone :+ views(j)
      j += 1
    }
    if (gone.nonEmpty || kept.size != views.size || kept.indices.exists(k => !(kept(k) eq views(k)))) into.children @= kept
    gone.foreach(_.dispose())
  }

  /** Whether `view`, drawn for `was`, took `now` in place: a paragraph's or a heading's new words, a code block's new
    * code and language, a list's items (numbered and spaced as they were, each item's blocks followed in
    * place, new ones added), a quote's blocks, a table's new rows (under the same header, where the table sorts and
    * filters). */
  def update(view: Component, was: MdBlock, now: MdBlock): Boolean = (view, was, now) match {
    case (f: BlockFrame, _, _) =>
      val took = update(f.view, was, now)
      if (took) f.block @= now
      took
    case (p: ParagraphView, MdBlock.Paragraph(_), MdBlock.Paragraph(content)) =>
      p.inlines @= content
      true
    case (p: ParagraphView, MdBlock.Heading(a, _), MdBlock.Heading(b, content)) if a == b =>
      p.inlines @= content
      true
    case (c: CodeBlockView, MdBlock.CodeBlock(_, _, _), MdBlock.CodeBlock(language, code, _)) =>
      c.languageNow @= language
      c.code @= code
      true
    case (l: ListView, _, next: MdBlock.BulletList) => l.take(next)
    case (q: QuoteView, _, MdBlock.Quote(blocks)) => q.take(blocks)
    case (t, MdBlock.TableBlock(align, header, _), next: MdBlock.TableBlock)
      if align == next.align && header == next.header =>
      everyui.render.TableAccess.update(t, next)
    case _ => false
  }
}
