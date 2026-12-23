package everyui.markdown

import everyui.component.{Component, Container, RichText}
import everyui.render.Platform
import everyui.table.{DataCell, DataColumn, DataTable, DataTableStyle}
import everyui.text.TextRun
import reactify.*

/** A Markdown table that sorts, filters, copies and exports (a `DataTable`, where the platform has one:
  * `everyui.render.TableAccess`), made only once it is wanted: at rest it is the table as it is drawn (`TableView`),
  * which a `DataTable` lays out alike, so a chat of answers with tables opens as fast as it did; the pointer coming
  * over it (unless it is selecting words), or the focus, makes the `DataTable` in its place. One whose filter shows at
  * rest (past `filterAfter` rows), or on a touch screen, whose tools always show, is a `DataTable` at once. Either way it is
  * as tall as its rows: the wheel turned down over it scrolls what it is in. */
private[everyui] class MarkdownTable(table: MdBlock.TableBlock, ctx: MarkdownContext, width: => Double) extends Container
  with Markable {
  private var block = table
  private val view: Var[Component] = own(Var(new Container))
  /** The table that sorts and filters, once it is made. */
  var rich: Option[DataTable] = None
  // the passages marked in its cells, row by row, the header's first, as last given
  private var marks: Vector[Vector[MarkSpan]] = Vector.empty

  size.width := width
  size.height := view().size.height()
  if (table.rows.size > MarkdownTable.filterAfter || MarkdownTable.touch) engage()
  else {
    show(new TableView(table, ctx, width))
    focusable @= true
    event.pointer.enter.attach(_ => wanted())
    event.pointer.move.attach(_ => wanted())
    focused.attach(on => if (on) engage())
  }

  /** The `DataTable` made in place of the plain table, if it is not yet: the focus on this goes to it. */
  def engage(): Unit = if (rich.isEmpty) {
    val made = new DataTable(MarkdownTable.columns(block, ctx), MarkdownTable.cells(block, ctx),
      DataTableStyle(MarkdownTable.points(ctx), ctx.tableLook(), ctx.quiet, ctx.direction), width)
    // as tall as its rows: a table in a page or a message never scrolls up and down within it, only sideways; but a
    // very long one (an agent's thousands of rows) scrolls within its own height, and only the rows that show are made
    made.maxHeight @= MarkdownTable.heightFor(block)
    made.onLink = href => ctx.press(href, made)
    made.hovered := event.pointer.over()
    rich = Some(made)
    if (marks.exists(_.nonEmpty)) made.cells @= cellsMarked
    focusable @= false
    show(made)
    if (focused()) made.focus()
  }

  /** `next`'s rows in place of its own: a `DataTable`'s that did not change keep what draws them; the plain table is
    * drawn again. */
  def take(next: MdBlock.TableBlock): Unit = {
    block = next
    rich match {
      case Some(t) =>
        // (its height first: a table grown past the long ones' count turns to making the rows that show before them)
        t.maxHeight @= MarkdownTable.heightFor(next)
        t.cells @= cellsMarked
      case None => show(new TableView(next, ctx, width))
    }
  }

  def markWords: Vector[String] = (block.header :: block.rows).toVector.flatMap(_.map(Passages.cell))

  /** The passages marked in its cells: in the plain table's, or in the rows of the `DataTable` (its header's are
    * not). */
  def mark(spans: Vector[Vector[MarkSpan]]): Unit = {
    val was = marks
    marks = spans
    view() match {
      case t: TableView => t.mark(spans)
      case _ => rich.foreach(t => if (spans != was) t.cells @= cellsMarked)
    }
  }

  def markUnit(i: Int): Component = view() match {
    case t: TableView => t.markUnit(i)
    case _ => this
  }

  def markText(i: Int): Option[RichText] = view.get match {
    case t: TableView => t.markText(i)
    case _ => rich.flatMap { t =>
      // (the header's cells are the first units, then each row's)
      val sizes = block.header.size :: block.rows.map(_.size)
      var row = 0
      var c = i
      while (row < sizes.size && c >= sizes(row)) {
        c -= sizes(row)
        row += 1
      }
      if (row < sizes.size && c >= 0) t.cellWords(row - 1, c) else None
    }
  }

  // the rows' cells, with the passages marked in them
  private def cellsMarked: Vector[Vector[everyui.table.DataCell]] = {
    var k = block.header.size
    MarkdownTable.cells(block, ctx).map(_.map { cell =>
      val spans = marks.lift(k).getOrElse(Vector.empty)
      k += 1
      if (spans.isEmpty) cell else cell.copy(runs = Passages.marked(cell.runs, spans))
    })
  }

  // the pointer over it, and not selecting words across it: what it shows is to be acted on
  private def wanted(): Unit = if (rich.isEmpty && (!Platform.selectsText() || Platform.selectedText().isEmpty)) engage()

  private def show(next: Component): Unit = {
    val was = view()
    view @= next
    children @= Vector(next)
    was.dispose()
  }

  override def kind: String = "MarkdownTable"
}

private[everyui] object MarkdownTable {
  /** How many rows a table has before its filter shows at rest, and it is a `DataTable` from the start. */
  val filterAfter: Int = 8
  /** How tall a very long table (past `DataTable.virtualAfter` rows) is, its rows scrolling within it. */
  val longHeight: Double = 480.0

  /** How tall `table` is drawn before its rows scroll: as tall as its rows (0), or `longHeight` where it is very long. */
  def heightFor(table: MdBlock.TableBlock): Double =
    if (table.rows.size > everyui.table.DataTable.virtualAfter) longHeight else 0.0
  // whether the platform is touched rather than pointed at: the tools always show there
  private def touch: Boolean = Platform.touchSupport() && !Platform.pointerSupport()

  def apply(table: MdBlock.TableBlock, ctx: MarkdownContext, width: => Double): Component =
    new MarkdownTable(table, ctx, width)

  /** Whether `view` is a table that took `table`'s rows in place. */
  def update(view: Component, table: MdBlock.TableBlock): Boolean = view match {
    case t: MarkdownTable =>
      t.take(table)
      true
    case _ => false
  }

  /** The size of a table's words: a little under the paragraphs'. */
  def points(ctx: MarkdownContext): Double = ctx.style.points * 0.94

  def columns(table: MdBlock.TableBlock, ctx: MarkdownContext): Vector[DataColumn] =
    table.align.indices.toVector.map { c =>
      val content = table.header.lift(c).getOrElse(Nil)
      DataColumn(MdInline.plain(content), align = Some(table.align(c)),
        runs = runs(content, ctx, ctx.tableLook().headerWeight))
    }

  def cells(table: MdBlock.TableBlock, ctx: MarkdownContext): Vector[Vector[DataCell]] =
    table.rows.toVector.map(_.toVector.map(content => DataCell(MdInline.plain(content), runs(content, ctx, 400))))

  // a cell's runs, its words in the app's colour where it gives one (`MarkdownStyle.textColor`), as a table drawn as it
  // is has them: a data table's cells are otherwise in its own
  private def runs(content: List[MdInline], ctx: MarkdownContext, weight: Int): List[TextRun] = {
    val all = MarkdownRuns.parts(content, points(ctx), weight, ctx.breaks, ctx.mentions(), ctx.pressesMentions(),
      code = MarkdownRuns.codeColor(ctx.style)).flatMap(_.runs)
    ctx.style.textColor match {
      case Some(c) =>
        val words = MarkdownRuns.hex(c)
        all.map(r => if (r.color.isEmpty) r.copy(color = words) else r)
      case None => all
    }
  }
}
