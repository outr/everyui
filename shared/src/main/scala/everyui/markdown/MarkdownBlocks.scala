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
    case MdBlock.CodeBlock(language, code, _) if language.nonEmpty && Markdown.blocks(language).nonEmpty =>
      // one the app draws itself (`Markdown.blocks`), framed with its actions as a paragraph is
      val draw = Markdown.blocks(language).get
      val now = Var(block)
      val actions = MarkdownBlocks.actions(BlockKind.Code, ctx, () => now.get)
      val rtl = ctx.rightToLeft(List(block))
      if (actions.isEmpty) fenced(block, language, code, draw, () => width, rtl)
      else new BlockFrame(actions, now, w => fenced(block, language, code, draw, w, rtl), width, rtl)
    case MdBlock.CodeBlock(_, _, _) | MdBlock.Quote(_) | MdBlock.Rule | MdBlock.Definitions(_) =>
      plain(block, ctx, width, depth)
    case _ =>
      // one without actions (a plain message's words) is drawn as it is, keeping nothing for them
      val now = Var(block)
      val actions = MarkdownBlocks.actions(MarkdownBlock.kindOf(block).get, ctx, () => now.get)
      if (actions.isEmpty) plain(block, ctx, width, depth)
      else new BlockFrame(actions, now, w => plain(block, ctx, w(), depth), width, ctx.rightToLeft(List(block)))
  }

  // a code block in `language` drawn by the app's `draw` (`Markdown.blocks`), with what it is when copied
  private def fenced(block: MdBlock, language: String, code: String, draw: Fence => Component, width: () => Double,
                     rtl: Boolean): Component = {
    val view = new FenceView(language, code, draw, width(), rtl)
    view.copyAs @= copyAs(block)
    view
  }

  // `block` drawn as it is, with what it is when copied
  private def plain(block: MdBlock, ctx: MarkdownContext, width: => Double, depth: Int): Component = {
    // by its kind's part (`Markdown.parts`), where the app changed it; else EveryUI's own at once
    val view = Markdown.parts.of(block) match {
      case Some(part) if !MarkdownParts.plain(part) =>
        part(new MarkdownPart(block, () => width, depth, () => drawn(block, ctx, width, depth)))
      case _ => drawn(block, ctx, width, depth)
    }
    view.copyAs @= copyAs(block)
    view
  }

  /** The actions the providers of `ctx` (`Markdown.blockActions`, a view's `actions`) give a block of `kind`, in their
    * order, the block read through `current` as they run. */
  def actions(kind: BlockKind, ctx: MarkdownContext, current: () => MdBlock): List[BlockAction] = {
    val providers = ctx.blockActions()
    if (providers.isEmpty) Nil
    else {
      val b = new MarkdownBlock(kind, ctx.within, current, ctx.breaks)
      providers.flatMap(p => BlockAction.buttonsOf(p, b))
    }
  }

  /** What `block` is when words selected across it are copied (`Component.copyAs`). */
  def copyAs(block: MdBlock): String = block match {
    case _: MdBlock.Paragraph => "p"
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
    case p: MdBlock.Paragraph => new ParagraphView(p.pieces, ctx, width, ctx.style.points)
    case MdBlock.Heading(level, content) =>
      val heading = new ParagraphView(MdPieces(content), ctx, width, ctx.style.heading(level), 700)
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
      new ParagraphView(MdPieces(lines.flatMap(l => List(MdInline.HardBreak, MdInline.CodeSpan(l))).drop(1)), ctx.copy(quiet = true),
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
    case g: MarkdownGap => if (g.fills) None else nothing
    case c: Container if c.children().isEmpty && c.size.height() <= 0.0 => Some(0.0)
    case _ => None
  }

  /** What says how wide `view` would be drawn on its own, where that can change: none for a block whose width does
    * not. */
  def naturalOf(view: Component): Option[Val[Option[Double]]] = view match {
    case f: BlockFrame => Some(f.natural)
    case p: ParagraphView => Some(p.natural)
    case l: ListView => Some(l.natural)
    case q: QuoteView => Some(q.natural)
    case _ => None
  }

  /** How wide `view` would be drawn on its own now (`natural`), read as it is, without following it. */
  def naturalNow(view: Component): Option[Double] = view match {
    case f: BlockFrame => f.natural.get
    case p: ParagraphView => p.natural.get
    case l: ListView => l.natural.get
    case q: QuoteView => q.natural.get
    case g: MarkdownGap => if (g.fills) None else nothing
    case c: Container if c.children.get.isEmpty && c.size.height.get <= 0.0 => nothing
    case _ => None
  }
  // the width of a block that shows nothing
  private val nothing: Option[Double] = Some(0.0)

  /** Which way the first letter with a direction of `blocks`' words reads (`Bidi.firstStrong` of `words`), read only as
    * far as that letter: none where none has one. */
  def lean(blocks: List[MdBlock]): Option[Boolean] = {
    var found: Option[Boolean] = None
    var rest = blocks
    while (found.isEmpty && rest.nonEmpty) {
      found = rest.head match {
        case p: MdBlock.Paragraph => MarkdownBlocks.leanOf(p.pieces)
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

  /** Which way the first letter with a direction of a paragraph's `pieces` reads, read a piece at a time as far as
    * that letter (its pieces not made into a list: a long paragraph streaming in shares them). */
  def leanOf(pieces: MdPieces): Option[Boolean] = {
    var found: Option[Boolean] = None
    val w = pieces.walk(0)
    while (found.isEmpty && w.more) found = everyui.text.Bidi.firstStrong(MdInline.plain(w.next() :: Nil))
    found
  }

  /** The words of `blocks`, as plain text, for which way they read. */
  def words(blocks: List[MdBlock]): String = blocks.map {
    case MdBlock.ParagraphList(content) => MdInline.plain(content)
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
    // the children as they are to be, made only once one of them is not the one there was (a block growing in place,
    // an answer streaming in, makes nothing)
    var kept: Vector[Component] = null
    var gone: List[Component] = Nil
    var i = from
    while (i < now.size) {
      val view = if (i < was.size && i < views.size) views(i) else null
      if (view != null && (was(i) == now(i) || update(view, was(i), now(i)))) {
        if (kept != null) kept = kept :+ view
      }
      else {
        if (kept == null) kept = views.take(i)
        if (view != null) gone = view :: gone
        // (the block before it done changing, as an answer goes on past it: what measures its words let go once read,
        // for this one to measure in, `ProbeShelf`)
        if (i > 0 && i - 1 < kept.size) settle(kept(i - 1))
        kept = kept :+ make(now(i))
      }
      i += 1
    }
    val end = math.max(now.size, from)
    if (views.size > end) {
      if (kept == null) kept = views.take(end)
      var j = end
      while (j < views.size) {
        gone = views(j) :: gone
        j += 1
      }
    }
    if (kept != null) into.children @= kept
    gone.reverse.foreach(_.dispose())
  }

  /** `view` done changing, as an answer goes on past it (`ParagraphView.settle`): a paragraph, or the last block in a
    * list or a quote, as far down as they go (what else holds blocks holds its last one last). */
  def settle(view: Component): Unit = view match {
    case f: BlockFrame => settle(f.view)
    case p: ParagraphView => p.settle()
    // (a list's last item and a quote's blocks are last in them, under a row and a column of their own)
    case c: Container => c.children.get.lastOption.foreach(settle)
    case _ => ()
  }

  /** Whether `view`, drawn for `was`, took `now` in place: a paragraph's or a heading's new words, a code block's new
    * code and language, a list's items (numbered and spaced as they were, each item's blocks followed in
    * place, new ones added), a quote's blocks, a table's new rows (under the same header, where the table sorts and
    * filters). */
  def update(view: Component, was: MdBlock, now: MdBlock): Boolean = view match {
    case f: BlockFrame =>
      val took = update(f.view, was, now)
      if (took) f.block @= now
      took
    // (matched one at a time: a tuple of them made for each block at every token)
    case p: ParagraphView => now match {
      case n: MdBlock.Paragraph => was match {
        case _: MdBlock.Paragraph =>
          p.pieces @= n.pieces
          true
        case _ => false
      }
      case MdBlock.Heading(b, content) => was match {
        case MdBlock.Heading(a, _) if a == b =>
          p.pieces @= MdPieces(content)
          true
        case _ => false
      }
      case _ => false
    }
    case f: FenceView => now match {
      case MdBlock.CodeBlock(language, code, _) if f.language == language =>
        f.code @= code
        true
      case _ => false
    }
    case c: CodeBlockView => now match {
      case MdBlock.CodeBlock(language, code, _) => was match {
        case MdBlock.CodeBlock(_, _, _) =>
          c.languageNow @= language
          c.code @= code
          true
        case _ => false
      }
      case _ => false
    }
    case l: ListView => now match {
      case next: MdBlock.BulletList => l.take(next)
      case _ => false
    }
    case q: QuoteView => now match {
      case MdBlock.Quote(blocks) => q.take(blocks)
      case _ => false
    }
    case t => (was, now) match {
      case (MdBlock.TableBlock(align, header, _), next: MdBlock.TableBlock)
        if align == next.align && header == next.header =>
        everyui.render.TableAccess.update(t, next)
      case _ => false
    }
  }
}
