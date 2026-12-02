package everyui.markdown

import everyui.component.Container
import everyui.layout.VerticalLayout
import everyui.theme.Theme
import reactify.*

/** A block quote of a `MarkdownView`: its blocks, quieter, beside a bar in the quote colour, on the side its words
  * start from. Its actions (`MarkdownView.blockActions`: by default Copy quote, where there is a clipboard) sit in its
  * top corner at the other side (`BlockActionBar`), in room kept for them beside its words, so they never cover them;
  * it is at least as tall as they are, words shorter
  * than them centred beside them. A quote that grows takes its new blocks in place (`take`). */
class QuoteView(blocks: List[MdBlock], ctx: MarkdownContext, width: => Double, depth: Int) extends Container {
  // the room between its bar and its words (`Theme.density`), read as it is made
  private val gap = Theme.density().of(14.0)
  // its blocks as they are drawn, and which way their first letter with a direction reads
  private var shown: List[MdBlock] = blocks
  private var lean: Option[Boolean] = MarkdownBlocks.lean(blocks)
  private val actions: List[BlockAction] = MarkdownBlocks.actions(BlockKind.Quote, ctx, () => MdBlock.Quote(shown))
  private val bar: Option[BlockActionBar] =
    if (actions.isEmpty) None else Some(new BlockActionBar(actions, this, always = false))
  // the room kept for the actions beside the words
  private val room: Double = bar.map(b => b.room).getOrElse(0.0)
  private val line = new Container {
    size.width @= 3.0
    radius @= 1.5
    backgroundColor := MarkdownView.quoteBar()
  }
  private val body = new Container {
    size.width := QuoteView.this.size.width() - gap - room
    layout @= Some(VerticalLayout(ctx.style.spacing))
  }
  size.width := width
  private val inside = ctx.copy(quiet = true, within = BlockKind.Quote :: ctx.within)
  body.children ++= blocks.map(b => MarkdownBlocks.make(b, inside, body.size.width(), depth))
  body.position.left := (if (rtl) room else gap)
  line.position.left := (if (rtl) size.width() - line.size.width() else 0.0)
  bar.foreach(b => b.place(if (rtl) b.barLook.inset else size.width() - b.across - b.barLook.inset, 0.0))
  size.height := (if (bar.isEmpty) body.size.height() else math.max(body.size.height(), bar.get.barLook.side))
  // words shorter than the actions (a quote of a line) beside them, as the code block's label is beside its Copy
  body.position.top := (size.height() - body.size.height()) / 2.0
  line.size.height := size.height()
  // its actions before its words, for the keys as for the eye: Tab reaches them first
  children ++= List(line) ++ actionButtons ++ List(body)

  /** How wide it would be drawn on its own (see `MarkdownView.natural`): its blocks' widest, past the bar and the room
    * kept for its actions. */
  val natural: Val[Option[Double]] =
    // (none heard where the view does not measure, as none says how wide it is)
    if (!ctx.measures) own(Var[Option[Double]](None))
    else {
      val quoted = Vector(body)
      val widths = new NaturalWidth(this, () => quoted, gap + room)
      widths.follow()
      widths.width
    }

  /** Its actions' buttons, in order (Copy quote by default). */
  def actionButtons: Vector[BlockActionButton] = bar.map(_.buttons).getOrElse(Vector.empty)

  // whether its words read right to left
  private def rtl: Boolean = ctx.rightToLeftBy(lean)

  /** Whether it took `next`, its blocks as a quote that grows (an answer streaming in) has them, in place: reading as
    * it did, its blocks followed as a view's are. */
  def take(next: List[MdBlock]): Boolean = {
    val leans = MarkdownBlocks.lean(next)
    val fits = ctx.rightToLeftBy(leans) == rtl
    if (fits) {
      val was = shown
      shown = next
      lean = leans
      MarkdownBlocks.follow(body, was.toVector, next.toVector, 0,
        b => MarkdownBlocks.make(b, inside, body.size.width(), depth))
    }
    fits
  }

  override def kind: String = "QuoteView"
}
