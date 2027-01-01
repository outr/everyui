package everyui.markdown

import everyui.component.{Component, Container, MaterialIconView, TextView}
import everyui.component.types.{Semantics, TextDirection}
import everyui.PlatformKind
import everyui.i18n.Words
import everyui.layout.VerticalLayout
import everyui.render.Platform
import everyui.theme.{Icons, Theme}
import reactify.*

/** A list of a `MarkdownView`: each item's blocks stood in by the style's indent, after its marker: a bullet (a
  * different one a level down), its number, or a task's box, ticked or not. A tight list's items sit closer. The
  * markers stand on the side the list's words start from: the right for one that reads right to left. A list that
  * grows (an answer streaming in) takes its new items in place (`take`): its items' blocks followed as a view's are,
  * new items added. */
class ListView(list: MdBlock.BulletList, ctx: MarkdownContext, width: => Double, depth: Int) extends Container {
  private val style = ctx.style
  // what its items' blocks are drawn with: inside a list
  private val inside = ctx.copy(within = BlockKind.List :: ctx.within)
  private val gap = if (list.tight) style.spacing * 0.3 else style.spacing * 0.7
  private var bodies: Vector[Container] = Vector.empty
  // the list as it is drawn, and which way its first letter with a direction reads
  private var shown: MdBlock.BulletList = list
  private var lean: Option[Boolean] = MarkdownBlocks.lean(List(list))

  size.width := width
  layout @= Some(VerticalLayout(gap))
  semantics @= Semantics.list
  children ++= list.items.indices.map(i => item(list.items(i), i))

  /** How wide it would be drawn on its own (see `MarkdownView.natural`): its items' widest, past the indent. */
  val natural: Val[Option[Double]] =
    // (none heard where the view does not measure, as none says how wide it is)
    if (!ctx.measures) own(Var[Option[Double]](None))
    else {
      val widths = new NaturalWidth(this, () => bodies, style.indent)
      widths.follow()
      // (and again as items are added)
      children.attach(_ => widths.follow())
      widths.width
    }

  /** Whether it took `next` in place: numbered, spaced and reading as it was, each of its items a task as it was (or
    * not one), and no fewer items. Each item's blocks are followed in place and new items added. */
  def take(next: MdBlock.BulletList): Boolean = {
    val was = shown.items
    // (from its first block where it was found there and that block is as it was, not from all its words again)
    val first = next.items.headOption.flatMap(_.blocks.headOption)
    val leans = if (lean.nonEmpty && first == shown.items.headOption.flatMap(_.blocks.headOption) &&
      first.flatMap(b => MarkdownBlocks.lean(List(b))) == lean) lean else MarkdownBlocks.lean(List(next))
    val fits = next.ordered == shown.ordered && next.start == shown.start && next.tight == shown.tight &&
      next.items.size >= was.size && was.indices.forall(i => was(i).task == next.items(i).task) &&
      ctx.rightToLeftBy(leans) == rtl
    if (fits) {
      shown = next
      lean = leans
      var i = 0
      var rest = next.items
      var before = was
      while (before.nonEmpty) {
        val body = bodies(i)
        MarkdownBlocks.follow(body, before.head.blocks.toVector, rest.head.blocks.toVector, 0,
          b => MarkdownBlocks.make(b, inside, body.size.width(), depth + 1))
        before = before.tail
        rest = rest.tail
        i += 1
      }
      if (rest.nonEmpty) children ++= rest.indices.map(k => item(rest(k), i + k))
    }
    fits
  }

  private def item(it: MdItem, i: Int): Container = {
    val row = new Container
    val body = new Container {
      size.width := row.size.width() - style.indent
      layout @= Some(VerticalLayout(if (list.tight) style.spacing * 0.3 else style.spacing))
    }
    bodies = bodies :+ body
    body.children ++= it.blocks.map(b => MarkdownBlocks.make(b, inside, body.size.width(), depth + 1))
    val mark = marker(it, i)
    row.size.width := size.width()
    row.semantics @= Semantics.listItem
    row.copyAs @= "li"
    // the bullet or number is the list's, not the words'
    mark.copyAs @= "none"
    body.position.left := (if (rtl) 0.0 else style.indent)
    row.size.height := math.max(body.size.height(), mark.size.height())
    row.children ++= List(mark, body)
    row
  }

  /** The item's marker, placed in the indent: a number up against the words, a bullet or a box further out. */
  private def marker(it: MdItem, i: Int): Component = it.task match {
    case Some(done) =>
      // (the box (`Icons`) and its gap from the words (`Theme.density`) read as it is made, not where it is placed)
      val boxGap = Theme.density().of(5.0)
      val box = new MaterialIconView(if (done) Icons.checked() else Icons.unchecked(),
        style.points * 1.15)
      box.color := (if (done) Theme.accent() else Theme.muted())
      box.semantics @= Semantics("checkbox", label = Words(if (done) "markdown.done" else "markdown.notDone"))
      box.position.top @= style.points * 0.14
      place(box, style.indent - box.size.width() - boxGap)
      box
    case None =>
      val words =
        if (list.ordered) (list.start + i).toString + "."
        else if (depth % 3 == 0) "•" else if (depth % 3 == 1) "◦" else ListView.square
      val mark = TextView(words, style.points, style.wordsColor(ctx.quiet))
      // "1." reads as the list does: ".1" in a list that reads right to left
      mark.direction := (if (rtl) TextDirection.RightToLeft else TextDirection.LeftToRight)
      val numberGap = Theme.density().of(6.0)
      if (list.ordered) place(mark, style.indent - numberGap - mark.size.width())
      else place(mark, style.indent * 0.3)
      mark
  }

  // whether its words read right to left
  private def rtl: Boolean = ctx.rightToLeftBy(lean)

  /** `c` at `left` in the indent, from the right in a list that reads right to left. */
  private def place(c: Component, left: => Double): Unit =
    c.position.left := (if (rtl) size.width() - left - c.size.width() else left)

  override def kind: String = "ListView"
}

object ListView {
  /** A small square, the mark of a list two deep. Apple's devices draw the character as an emoji (a box, or a black square
    * on a dark page) unless it is said to be text. */
  def square: String =
    if (Platform.kind == PlatformKind.IOS || Platform.kind == PlatformKind.TvOS) "▪\uFE0E" else "▪"
}
