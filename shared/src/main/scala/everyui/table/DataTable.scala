package everyui.table

import everyui.{Color, Gradient, GradientStop}
import everyui.clipboard.Clipboard
import everyui.component.{Component, Container, Link, MaterialIconView, OnScreen, RichText, ScrollContainer, TextView}
import everyui.component.types.{Semantics, TextAlign, WhiteSpace}
import everyui.component.feature.MeasuredFeature
import everyui.event.{Key, KeyEvent, PointerEvent}
import everyui.file.Files
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.kit.{SearchField, Toast}
import everyui.layout.{Layout, LayoutPass, VerticalLayout}
import everyui.list.{ListRow, Pointers, VirtualList}
import everyui.markdown.{TableLook, TableWidths}
import everyui.menu.{Menu, MenuItem}
import everyui.paging.PagedSource
import everyui.render.{Gestures, Platform}
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys, Policy}
import everyui.theme.{FocusLook, Icons, Lighting, Theme}
import reactify.*

/** A table of rows of words that the person can sort, filter, copy and export: an app's own data (`DataTable(columns,
  * rows)`, or `DataTable.of(items)(columns)` from typed items), and every Markdown table (`MarkdownView`).
  *
  * It is laid out as a Markdown table always was (`TableWidths`), and drawn as its style's `look` says (`TableLook`: by
  * default a header band, every second row striped, rounded corners and no rules between the cells): each column as
  * wide as its widest cell on one line where all fit, else sharing the width so a column of phrases wraps more than one
  * of short words, no word ever cut; only where the widest words alone are wider than it does it scroll sideways, a
  * shade at each edge with more beyond it. Cells wrap within their columns rather than being cut, so there is nothing
  * hidden for a tip to show. Taller than `maxHeight`, its rows scroll under a header that stays.
  * A table whose words read right to left has its first column at the right.
  *
  *   - Sort: a click or a tap on a header (or Enter on it) sorts the rows by that column, up, then down, then back as
  *     they came, an arrow by the header saying which; numbers sort by their value, dates by when they are, words as
  *     the language orders them (`CellValues`). The header says so to a screen reader (`aria-sort`).
  *   - Filter: past `filterAfter` rows a field over the table hides the rows without every word typed in it (in any
  *     cell, whatever the case), "12 of 60" beside it.
  *   - Choose: a click on a row chooses it (again, it is let go), Shift+click the rows from the last one chosen to it,
  *     Ctrl or Command+click adds or takes away one; a finger's tap adds or takes away, on any device. Ctrl or
  *     Command+C copies the rows chosen (or, with none, the cell the keys are on) as tab-separated lines under the
  *     header, so they paste into a spreadsheet; where the page has words selected with the pointer (a drag across
  *     cells, on the web) those are copied instead, as the browser copies them.
  *   - Open: where its rows open something (`onOpen`: a detail pane), a click or a tap on a row opens it, as Enter on
  *     the one the keys are on (OK on a remote) does, and it is the row open (`opened`), washed faintly in the accent
  *     until another opens; the rows show the pointer's hand and a wash under it, and to a screen reader are rows
  *     told that they open, the open one current. Shift+click and Ctrl or Command+click still choose, as Space and
  *     Shift with the arrows do.
  *   - Copy and export: the tools' button (⋮), shown while the pointer is over the table or the focus is in it, and
  *     always on a touch screen, copies the rows showing (sorted and filtered) as tab-separated lines or as Markdown,
  *     or hands them over as a CSV or a Markdown file (`Files.download`: the browser's downloads on the web, the save
  *     dialog on the desktop and Android). Where the platform has no clipboard the copies are not offered, nor the
  *     files where it cannot save one.
  *   - Widths: the handle at each heading's end is dragged to make its column wider or narrower (`widths`, by column
  *     key, the app's to keep), and a double-click on it fits the column to its cells.
  *   - Edit: where it is `editable`, a double-click or a double tap on a cell (of a column that is `editable`), or F2
  *     on the one the keys are on, types over it in place: Enter or leaving the field keeps it where the app's
  *     `commit` takes it (`edited` hears it), Escape keeps what it was.
  *   - Edits pending: what the app has yet to apply, marked by it on cells (`cellStates`) and rows (`rowStates`): a
  *     changed cell washed in the theme's warning colour, a new row in its success colour, a deleted one in its danger
  *     colour, dimmed and struck through, a bar of the colour at the start of a row with an edit, and each told to a
  *     screen reader ("changed", "new", "deleted"). Where the app can put them back (`onRevert`), a cell's and a row's
  *     menu offer Revert.
  *   - A row's menu: where the app gives one (`rowMenu`: Delete row, say), the secondary button or a finger held on a
  *     row, the menu key or Shift+F10, or the ⋮ at the end of the row under a hovering pointer opens it, its entries
  *     acting on the rows chosen where the row is one of them, else on it alone (`RowRef`); none chooses anything.
  *     `record(row)` shows a row as a table of its columns' names and values.
  *   - Keys: the table takes the focus as one stop (Tab goes on past it). The arrows move between its cells (Up from the
  *     first row reaches the header), Home and End to the first and last column (with Ctrl, row), Page Up and Down a
  *     page of rows; Space or Enter chooses the row (Enter on a header sorts, and opens a row where rows open),
  *     Shift with Up or Down chooses as it goes, Ctrl or Command+A chooses every row showing, Escape lets them go.
  *
  * Past `DataTable.eager` rows, the rows are made a page a turn after the first page is drawn, and only the widest cells
  * of each column (by their characters and their longest words) are measured for the columns' widths, so a long table
  * does not hold the page up as it is made, nor as it is filtered: a cell wider than those measured wraps.
  *
  * Past `DataTable.windowAfter` rows, where they are more than show at once, only the rows that show are made, each as
  * tall as it is drawn, a row not yet drawn taken to be a line tall: those its `maxHeight` shows as they scroll within
  * it, or, as tall as its rows (`maxHeight` 0), those the scroll it is in shows (a page's `ScrollContainer`, a
  * `VirtualList`'s row, a chat's message). A table of a hundred thousand rows costs what one of fifty does, its filter,
  * sort, copies and exports still over every row; a short one, all of which shows, is made whole.
  *
  * A table of a server's rows, a page at a time (`DataTable.paged`, over a `PagedSource` of rows of cells, a file read a
  * page at a time as much as a server's results), is drawn and worked the same way, what has not come yet a grey bar
  * in each cell. Its filter field is offered where the source can be searched (`PagedSource.searchable`), its words
  * going to the source (`PagedSource.query`), which finds the matches as it likes, saying how far it has got
  * ("Searching… 38%") and how many it found where it knows; a heading sorts the rows where the source can sort by it
  * (`PagedSource.sortable`, by the column's `key`). What is copied is the rows that have come, and says so; an export
  * is every row matching, read from the source a page at a time into the file the person chose (`Files.saveStream`),
  * never held whole, its progress beside the filter with a button to stop it; and the rows that have come can be
  * exported alone. The columns are as wide as the first page's cells want.
  *
  * {{{
  *   val table = DataTable(Vector(DataColumn("Persona"), DataColumn("Conversations"), DataColumn("Last active")),
  *     personas.map(p => Vector(p.name, p.count.toString, p.last)))
  *   table.size.width := panel.size.width()
  *   table.name @= "personas"           // personas.csv
  * }}} */
class DataTable(initialColumns: Vector[DataColumn] = Vector.empty, initialCells: Vector[Vector[DataCell]] = Vector.empty,
                val style: DataTableStyle = DataTableStyle(), initialWidth: => Double = 600.0,
                val source: Option[PagedSource[Vector[DataCell]]] = None) extends Container {
  /** The columns: changed, the table is drawn again. */
  val columns: Var[Vector[DataColumn]] = own(Var(initialColumns))
  /** The rows' cells, a row a vector, as many as there are columns (missing ones empty): changed, the rows that did
    * not change keep what draws them. */
  val cells: Var[Vector[Vector[DataCell]]] = own(Var(initialCells))
  /** The column the rows are sorted by, and which way; None as they came. */
  val sort: Var[Option[ColumnSort]] = own(Var(None))
  /** The words a row must hold to show. */
  val filter: Var[String] = own(Var(""))
  // the filter's words on their way to the source, taken back as more are typed
  private var searching: () => Unit = () => ()
  /** When the ring round the cell the keys are on is drawn, and whether a mouse resting on a row that opens washes it
    * (`Lighting`): as the app says (`Theme.lighting`) until it is given its own. By default the ring shows only once
    * the keys have moved the cursor. */
  val lighting: Policy[Lighting] = own(Policy.follow(Theme.lighting))
  /** The rows chosen, by their index in `cells`. */
  val selection: Var[Set[Int]] = own(Var(Set.empty))
  /** What opens a row, where its rows open something (a detail pane): set, a click on a row or Enter on the one the
    * keys are on opens it, handing this the row's index in `cells` (of a server's rows, its place among them), which
    * sorting and filtering leave as it is. Its rows then show the pointer's hand and a wash as it passes over them,
    * and are rows to a screen reader, named by their words and told that they open; the row open (`opened`) is
    * washed faintly in the accent and is the current one. Choosing stays with the keys (Space, Shift with the
    * arrows, the shortcut and A) and with Shift or Ctrl or Command and a click, and copies are as they were. None,
    * the default, opens nothing: a click chooses, as it always has. */
  val onOpen: Var[Option[Int => Unit]] = own(Var(None))
  /** The row open, by its index in `cells` (of a server's rows, its place), drawn as such until another opens: opening
    * one sets it, and the app sets it itself, or clears it as what it opened closes. */
  val opened: Var[Option[Int]] = own(Var(None))
  /** Whether its rows open something (`onOpen`). */
  val opening: Val[Boolean] = own(Val(onOpen().nonEmpty))
  /** How many rows a table has before it offers its filter. */
  val filterAfter: Var[Int] = own(Var(8))
  /** The tallest the table is drawn before its rows scroll under its header (0: as tall as its rows). */
  val maxHeight: Var[Double] = own(Var(420.0))
  /** Whether it offers its tools (copy and export). */
  val tools: Var[Boolean] = own(Var(true))
  /** The name its files are given, without their extension. */
  val name: Var[String] = own(Var("table"))
  /** What a click on a link in a cell does: by default a path of this app is shown in place, anything else opened. */
  var onLink: String => Unit = href => Link.follow(href, newTab = !RichText.inApp(href))
  /** Whether its cells can be typed over in place (a double-click or a double tap on one, or F2 on the one the keys are
    * on), those of the columns that are `editable`: off, the default, they are only read. */
  val editable: Var[Boolean] = own(Var(false))
  /** Whether what was typed over a cell is taken: None takes it, `Some(why)` refuses it, saying why under the field,
    * which stays. By default everything typed is taken. Taken, it is in the row's cell (the source's row, for a server's,
    * where its key is unchanged) and `edited` hears it: an app saves it there. */
  val commit: Var[CellEdit => everyui.async.Task[Option[String]]] =
    own(Var((_: CellEdit) => everyui.async.Task.pure(None: Option[String])))
  /** A cell typed over, once it is taken. */
  val edited: Channel[CellEdit] = Channel[CellEdit]
  /** The columns' widths as the person set them, by column key (`keyOf`): dragging the handle at a heading's end sets
    * one, a double-click on it fits the column to its cells, and the app may keep them and give them back. A column not
    * in it is as wide as the table shares its width (`TableWidths`); wider together than the table, the columns scroll
    * sideways. */
  val widths: Var[Map[String, Double]] = own(Var(Map.empty))
  /** The edits pending on cells that are not yet applied, by (row, column): the row its index in `cells` (of a
    * server's rows, its place), as `selection` has it. A `Changed` cell is washed in the theme's warning colour and is
    * "changed" to a screen reader. The app keeps it: set as a cell is typed over (`edited`), cleared as the edits are
    * applied or reverted. */
  val cellStates: Var[Map[(Int, Int), EditState]] = own(Var(Map.empty))
  /** The edits pending on whole rows, by row: a `New` row is washed in the theme's success colour, a `Deleted` one in
    * its danger colour, dimmed and its words struck through, and a `Changed` one has its cells' washes; each has a bar
    * of its colour at its start, seen on a chosen row too, and is "new", "deleted" or "changed" to a screen reader. */
  val rowStates: Var[Map[Int, EditState]] = own(Var(Map.empty))
  /** What puts an edit back, where the app can: set, the menu of a cell with an edit (`cellStates`) offers Revert cell,
    * and of a row with any (`rowStates`, or a cell's), Revert row, each handing this what to put back; the app then
    * changes `cells` and the states. A row menu opened on rows chosen together offers Revert N rows, which hands each
    * row with an edit over in turn. */
  val onRevert: Var[Option[Revert => Unit]] = own(Var(None))
  /** The entries of a row's own menu, where it has one: handed the row it was opened on (`RowRef`), and the rows its
    * entries act on, which are the rows chosen where that row is one of them, else that row alone. Opened by the
    * secondary button or a finger held on a row, the menu key or Shift+F10 on the row the keys are on, or the ⋮ at the
    * row's end the pointer is over (where a pointer hovers: a finger holds the row instead). Revert (`onRevert`) comes
    * after the app's entries where it applies. None of these choose a row or let a choice go: the keys go to the cell
    * it was opened on. A row with no entries opens nothing, and the page's own menu shows (Copy, on the web). */
  val rowMenu: Var[Option[RowRef => List[MenuItem]]] = own(Var(None))
  // a drag on a handle just ended, whose release is not a click on the heading under it
  private var resizing = false
  // the cell being typed over, and what lets it go; and the last click, for a second on the same cell
  private var editing: Option[() => Unit] = None
  private var lastClick: Option[(Int, Int, Double)] = None
  // the scroll the table is in, where it is as tall as its rows (`maxHeight` 0): what shows of its rows is what that
  // scroll shows of it
  private val pageScroll: Var[Option[Component]] = own(Var(None))
  // what stops it following that scroll
  private var unfollowPage: () => Unit = () => ()
  /** Whether only the rows that show are made: a table of a server's rows, or one past `DataTable.windowAfter` rows
    * that are more than show, scrolled within its `maxHeight` or, as tall as its rows, in a scroll it is in. */
  val windowed: Val[Boolean] = own(Val(source.nonEmpty || (cells().size > DataTable.windowAfter &&
    (if (maxHeight() > 0.0) cells().size * DataTable.lineHeight(style) > maxHeight() else pageScroll().nonEmpty))))
  /** How many rows an export of a server's rows has written so far, while it runs. */
  private val written: Var[Option[Int]] = own(Var(None))
  val exporting: Val[Option[Int]] = written
  private var stopExport = false
  // moved on as the source's rows come and go, for what reads them to follow
  private val sourced: Var[Int] = own(Var(0))

  // the sizes its own controls are drawn at (`DataTable.defaults.look`), read as it is made
  private[table] val tableLook: DataTableLook = DataTable.defaults.look()
  private val look = style.look
  private val pad = look.across
  private val columnCount: Val[Int] = own(Val(columns().size))
  // the rows, by their index in `cells`, as they are made; and a count that changes as they are
  private var slots: Vector[Option[DataRow]] = Vector.empty
  // the handles at the headings' ends, made with the columns
  private[table] var handles: Vector[Container] = Vector.empty
  // where only the rows that show are made (`windowed`): each row's height, measured where it was drawn
  private val heights = new RowHeights(DataTable.lineHeight(style))
  // what is drawn at each place: the row there, its cells, and what draws them (a row, or a grey bar a cell)
  private var rowsDrawn: Map[Int, (Int, Option[Vector[DataCell]], Container)] = Map.empty
  // the first page's cells, for a server's rows' columns' widths and what each holds
  private var firstRows: Vector[Vector[DataCell]] = Vector.empty
  private var filling = false
  private val made: Var[Int] = own(Var(0))
  private var making = 0
  // the words of each row, in lower case, for the filter
  private var haystacks: Vector[String] = Vector.empty
  // the cells of a long table measured for its columns' widths: each one's column, on one line and a word to a line,
  // until they have been read; then what they read (`settle`)
  private var samples: Vector[(Int, RichText, RichText)] = Vector.empty
  private var sampled: Vector[(Int, Double, Double)] = Vector.empty
  // the measuring cells made and not yet out of sight with the others
  private var unplaced: Vector[RichText] = Vector.empty
  // what each column holds, found once for the cells it was found for
  private var kinds: Vector[ColumnKind] = Vector.empty
  private var kindsFor: AnyRef = null
  // where the keys are: the row (-1 the header, else an index in `cells`) and the column; and the row a choice runs from
  private val cursor: Var[(Int, Int)] = own(Var((-1, 0)))
  private val ringShown: Var[Boolean] = own(Var(false))
  private var anchor: Option[Int] = None
  // its columns from the right where its words read right to left
  private val mirrored: Boolean = everyui.text.Bidi.rightToLeft(style.direction.value,
    initialColumns.map(_.title).mkString(" "), Direction.rtl())

  // each cell measured out of sight and taking no room: on one line, and a word to a line
  private val twins: Container = new Container {
    size.width @= 0.0
    size.height @= 0.0
    visible @= false
  }
  // the filter's words as the rows take them: changed with the layout held, so the rows that come and go are laid out
  // once for the change rather than once each
  private val query: Var[String] = own(Var(""))
  private[table] val passing: Val[Vector[Boolean]] = own(Val {
    made()
    val typed = query().trim.toLowerCase
    val words = if (typed.isEmpty) Vector.empty[String] else typed.split("\\s+").toVector
    if (words.isEmpty) Vector.fill(haystacks.size)(true) else haystacks.map(h => words.forall(w => h.contains(w)))
  })
  // the rows in the order they are sorted, those the filter hides among them
  private val ordered: Val[Vector[Int]] = own(Val {
    val all = cells()
    // (a server's rows come sorted)
    if (source.nonEmpty) Vector.empty[Int] else sort() match {
      case Some(s) if s.column < columnCount() =>
        CellValues.order(all.map(r => r.lift(s.column).map(_.text).getOrElse("")), kindOf(s.column), s.ascending)
      case _ => all.indices.toVector
    }
  })
  /** The rows in the order they show: sorted where the table is, and those the filter hides left out. Of a table of a
    * server's rows, none: they are the source's (`loaded` has those that have come). */
  val shown: Val[Vector[Int]] = own(Val {
    val pass = passing()
    ordered().filter(i => i >= pass.size || pass(i))
  })
  // the header's row, made again with the columns
  private val head: Var[DataRow] = own(Var[DataRow](null))
  // each column's widest measured cell of the rows, a word to a line and on one line, kept as they are measured
  private val bodyLeast: Var[Vector[Double]] = own(Var(Vector.empty))
  private val bodyMost: Var[Vector[Double]] = own(Var(Vector.empty))
  // how each column's cells are aligned, found for the columns and the cells
  private[table] val aligns: Var[Vector[TextAlign]] = own(Var(Vector.empty))
  private val least: Val[Vector[Double]] = own(Val(widest(words = true)))
  private val most: Val[Vector[Double]] = own(Val(widest(words = false)))
  // room for the page's scrollbar beside the columns, where the rows are surely too many to show at once and the page draws
  // one (the web): over the room's end (its left in a right-to-left page), never over the last column's words. By all the
  // rows, not those the filter shows, so filtering never changes the columns' widths (and so every cell's lines)
  private val gutter: Val[Double] = own(Val(if (Platform.nativeScroll() && maxHeight() > 0.0 &&
    rowTotal * DataTable.lineHeight(style) > maxHeight()) DataTable.gutter else 0.0))
  // each column as wide as the person set it (`widths`), else as the table shares its width
  private val laidOut: Val[Vector[Double]] = own(Val {
    val set = widths()
    val shared = TableWidths(least(), most(), size.width() - gutter())
    shared.indices.toVector.map(c => set.get(keyOf(c)).map(w => math.max(DataTable.narrowest, w)).getOrElse(shared(c)))
  })
  private val starts: Val[Vector[Double]] = own(Val(laidOut().scanLeft(0.0)(_ + _).dropRight(1)))
  private[table] val across: Val[Double] = own(Val(laidOut().foldLeft(0.0)(_ + _) + gutter()))
  private val headHeight: Val[Double] = own(Val(Option(head()).map(_.size.height()).getOrElse(0.0)))

  // the rows, in a column, under the header; and the rules down between the columns, over them, where the look rules them
  // (only the rows that show, each placed where it starts, where it makes no more)
  private val body = new Container {
    layout := (if (windowed()) None else Some(VerticalLayout(0.0)))
  }
  private val lines = new Container {
    // This decoration spans the entire body, including tables without rules. It must not intercept
    // the pointer over the cells underneath it, or their words cannot be selected or links followed.
    Gestures.passThrough(node)
  }
  private val rows = new ScrollContainer
  private val grid: Container = new Container {
    semantics @= Semantics("table")
    copyAs @= "table"
    radius @= look.radius
    focusable @= true
    clickFocus @= true

    override def keysWithin(e: KeyEvent): Option[() => Unit] = None
    override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(e)
    override def keysListed: List[everyui.keymap.Command] =
      keys.listed(new DataTable.KeyCtx(DataTable.this, KeyEvent(Key.Other, "")))
    override def keepsEvent(e: KeyEvent): Boolean = keysOn(e).nonEmpty
  }
  // the table's edge, over the header and the rows
  private val edge = TableLook.edge(look)
  /** Where each row shows, by its index in `cells`: its place among the rows showing (0 the first), or -1 where the
    * filter hides it. Found only where the rows are striped. */
  private[table] val places: Val[Vector[Int]] = own(Val(if (!look.zebra) Vector.empty else {
    val at = shown().zipWithIndex.toMap
    Vector.tabulate(cells().size)(i => at.getOrElse(i, -1))
  }))
  /** Whether the focus is on the table itself, and so its choice drawn in the accent. */
  private[table] val active: Val[Boolean] = own(Val(grid.focused()))
  private val scroll = new ScrollContainer(horizontal = true, followsDirection = mirrored)
  // where the table starts across its width: at its right where its columns run from the right
  private val gridLeft: Val[Double] = own(Val(if (mirrored) size.width() - scroll.size.width() else 0.0))
  // how far there is to scroll on each side: its start is its right end where it runs from the right
  private val beyond: Val[Double] = own(Val(math.max(0.0, across() - scroll.size.width())))
  private val fromRight: Val[Boolean] = own(Val(mirrored && Direction.rtl()))
  /** Whether it is made for a pointer that hovers (its tools shown on hover) or for a finger (always shown). */
  private val touch: Boolean = Platform.touchSupport() && !Platform.pointerSupport()
  private val onAndroid: Boolean = Platform.kind == everyui.PlatformKind.Android
  private val copies: Boolean = Clipboard.copies
  private val saves: Boolean = Files.savable
  // whether the tools are wanted at all, the filter is offered, and the pointer is over it or the focus in it
  private val offered: Val[Boolean] = own(Val(tools() && (copies || saves)))
  // (a server's rows by the server, where it can be searched)
  private val filtering: Val[Boolean] = own(Val(source match {
    case Some(s) => s.searchable()
    case None => cells().size > filterAfter()
  }))
  /** Whether the pointer is over it as what holds it knows (a Markdown table made under the pointer, which hears no
    * pointer come in). */
  private[everyui] val hovered: Var[Boolean] = own(Var(false))
  private lazy val near: Val[Boolean] = own(Val(hovered() || event.pointer.over() ||
    Focus.focused().exists(f => Focus.within(f, this))))
  // room beside the table for its tools, where it is narrower than its width
  private val beside: Val[Boolean] = own(Val(size.width() - across() >= tableLook.toolSize + tableLook.toolGap))
  // the line over the table: the filter, or the tools on a touch screen with no room beside the table
  private val barred: Val[Boolean] = own(Val(filtering() || written().nonEmpty || (touch && offered() && !beside())))
  private val barHeight: Val[Double] = own(Val(if (barred()) tableLook.fieldHeight + tableLook.barGap else 0.0))
  private val leftShade = shade(true)
  private val rightShade = shade(false)
  private var bar: Option[Container] = None
  private var toolButton: Option[Container] = None
  // the ring round the cell the keys are on, while they move it
  private val ring = new Container {
    borderWidth := FocusLook.widthOf(2.0)
    borderColor := FocusLook.ringOf(Theme.accent())
    // glowing, where the app's focus look has a glow (`FocusLook.glow`): it is shown only while the keys move it
    if (FocusLook.glowing) FocusLook.glow(this, () => true)
    radius @= 2.0
    Gestures.passThrough(node)
  }
  // how far the ring reaches out of the cell: its offset and its width where the app's focus look sets it off
  // (`FocusLook.ringOffset`), else nothing, the ring on the cell's edge; read as it is made
  private val ringReach: Double =
    if (FocusLook.offset) Theme.focusLook().ringOffset.get + FocusLook.widthOf(2.0) else 0.0

  // the columns' widths found again once the measuring cells' sizes are read: once a batch, however many were measured
  twins.layout @= Some(new Layout {
    def layout(container: Container, children: Vector[Component]): Unit = recount()
    def fitsWidth(): Boolean = false
    def neighbour(container: Container, children: Vector[Component], from: Component, direction: Key): Option[Component] =
      None
  })
  size.width := initialWidth
  body.size.width := across()
  lines.size.width := across()
  lines.size.height := body.size.height()
  rows.content.children ++= List(body, lines)
  rows.size.width := across()
  rows.size.height := (if (maxHeight() <= 0.0) body.size.height()
    else math.min(body.size.height(), math.max(tableLook.toolSize * 2.0, maxHeight() - headHeight())))
  rows.position.top := headHeight()
  grid.size.width := across()
  grid.size.height := headHeight() + rows.size.height()
  TableLook.clip(grid, edge)
  grid.children ++= List(rows, edge, ring)
  scroll.content.children += grid
  scroll.size.width := math.min(size.width(), across())
  // the scrollbar under the table where the page draws one, never over its last row
  scroll.size.height := grid.size.height() + scroll.scrollbarRoom()
  scroll.position.left := gridLeft()
  scroll.position.top := barHeight()
  size.height := barHeight() + scroll.size.height()
  children ++= List(twins, scroll, leftShade, rightShade)

  ring.visible := lighting().lit(grid.focused(), ringShown())
  ring.position.left := columnLeft(cursor()._2) - ringReach
  ring.size.width := columnWidth(cursor()._2) + ringReach * 2.0
  ring.position.top := {
    val (row, _) = cursor()
    (if (row < 0) 0.0 else rowOf(row).map(r => headHeight() + r.position.top() - rows.offset()).getOrElse(0.0)) -
      ringReach
  }
  ring.size.height := {
    val (row, _) = cursor()
    (if (row < 0) headHeight() else rowOf(row).map(_.size.height()).getOrElse(0.0)) + ringReach * 2.0
  }

  drawHead()
  ordered.attach(_ => arrange())
  made.attach(_ => arrange())
  cells.attach(_ => build())
  filter.attach(v => LayoutPass.batch(query @= v))
  columns.attach(_ => drawHead())
  // only the rows that show, made again as the rows scroll, as the room for them changes, and from the start as the
  // table turns from making every row to making those that show, or back
  rows.offset.attach(_ => fill())
  rows.size.height.attach(_ => fill())
  // (the filter hides a row by its taking no room where every row is made; where only those showing are, they change)
  shown.attach(_ => if (windowed() && source.isEmpty) arrange())
  windowed.attach(_ => {
    dropWindow()
    val gone = slots.flatten
    slots = Vector.empty
    gone.foreach(_.dispose())
    build()
  })
  source.foreach { s =>
    // rows come, or go: drawn where they show, and the columns sized by the first page to come
    follow(s.changed, (_: Unit) => {
      sourced @= sourced() + 1
      if (samples.isEmpty && sampled.isEmpty) sampleFirst()
      fill()
    })
    // a new query, or sort: from the top, and nothing chosen
    follow(s.reset, (_: Unit) => {
      stopEditing()
      selection @= Set.empty
      anchor = None
      if (cursor()._1 >= 0) cursor @= ((-1, cursor()._2))
      dropWindow()
      heights.reset(s.count)
      rows.scrollTo(0.0)
      fill()
    })
    // the filter's words to the source a beat after the last key, so a word typed is one search, not one a letter
    filter.attach { v =>
      searching()
      searching = everyui.task.Delayed(DataTable.searchWait, () => if (s.query() != v.trim) s.query @= v.trim)
    }
    // and its sort: the source's, by the column's key
    sort.attach(now => s.sort @= now.map(o => Sorting(keyOf(o.column), o.ascending)))
  }
  build()
  // the scroll it is in found as it comes onto the screen, and followed while it is there (a table as tall as its rows)
  private val screen = new OnScreen(this, on => if (on) findPage() else unfollowPage())
  if (screen()) findPage()
  onDispose(() => {
    screen.stop()
    unfollowPage()
  })
  // the tools and the filter, made once they are first wanted
  barred.attach(on => if (on) showBar())
  if (barred()) showBar()
  offered.attach(_ => placeTools())
  if (touch) placeTools() else near.attach(on => if (on) placeTools())

  grid.event.click.attach(e => clicked(e))
  // Android gives a touch whole to the innermost view that takes one, and the rows' own scroll takes theirs: there the
  // rows' scroll hears a tap on a row and hands it on, which the grid round it never hears (elsewhere a press climbs)
  if (onAndroid) rows.event.click.attach { e =>
    e.consume()
    clicked(e)
  }
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  grid.event.key.down.attach(k => keysOn(k).foreach(f => f()))
  grid.focused.attach(on => if (!on) ringShown @= false)
  // the edits pending drawn on the rows drawn; a row made later draws its own as it is made
  cellStates.attach(_ => drawnRows.foreach(_.restyle()))
  rowStates.attach(_ => drawnRows.foreach(_.restyle()))
  // a row's menu listened for once there is one to give (a table without one hears the pointer as it did)
  rowMenu.attach(_ => offerMenus())
  onRevert.attach(_ => offerMenus())

  /** Rows sorted by column `c`: up, or down where they already are up, or as they came where they are down. A server's
    * rows only by a column it can sort by (`sorts`). */
  def sortBy(c: Int): Unit = if (c >= 0 && c < columnCount() && sorts(c)) sort @= (sort() match {
    case Some(ColumnSort(k, true)) if k == c => Some(ColumnSort(c, ascending = false))
    case Some(ColumnSort(k, false)) if k == c => None
    case _ => Some(ColumnSort(c))
  })

  /** Whether the rows can be sorted by column `c`: in memory, by any; of a server's, by those it says it can sort by
    * (`PagedSource.sortable`, by the column's `keyOf`). */
  def sorts(c: Int): Boolean = source.forall(_.sortable().contains(keyOf(c)))

  /** What a server knows column `c` by: its `key`, else its index. */
  def keyOf(c: Int): String = columns().lift(c).map(_.key).filter(_.nonEmpty).getOrElse(c.toString)

  /** What column `c` holds: as its column says, else as its cells are found to (`CellValues.infer`): of a server's
    * rows, as the first page's are. */
  def kindOf(c: Int): ColumnKind = columns().lift(c).flatMap(_.kind).getOrElse {
    val all = if (source.nonEmpty) firstRows else cells()
    if (!(kindsFor eq all)) {
      kinds = columns().indices.toVector.map(k => CellValues.infer(all.map(r => r.lift(k).map(_.text).getOrElse(""))))
      kindsFor = all
    }
    kinds.lift(c).getOrElse(ColumnKind.Text)
  }

  /** How column `c`'s cells are aligned: as it says, else numbers at the end and anything else at the start. */
  def alignOf(c: Int): TextAlign = columns().lift(c).flatMap(_.align).getOrElse(
    if (kindOf(c) == ColumnKind.Number) TextAlign.End else TextAlign.Start)

  /** The header's words, a column a cell. */
  def headerTexts: Vector[String] = columns().map(_.title)

  /** Row `i`'s words, a column a cell: of a server's rows, where it has come (else none). */
  def rowTexts(i: Int): Vector[String] = {
    val row = lineOf(i).getOrElse(Vector.empty)
    (0 until columnCount()).toVector.map(c => row.lift(c).map(_.text).getOrElse(""))
  }

  /** `which` rows (the rows showing, unless it says: of a server's, those that have come), tab-separated under the
    * header, for a spreadsheet's paste. A column not `exported` is left out of this and of every copy and export. */
  def tsv(which: Vector[Int] = everyRow): String = TableText.tsv(outHeader, which.map(outRow))
  /** `which` rows as a Markdown table. */
  def markdown(which: Vector[Int] = everyRow): String = TableText.markdown(outHeader, which.map(outRow), outAligns)
  /** `which` rows as comma-separated lines (RFC 4180). */
  def csv(which: Vector[Int] = everyRow): String = TableText.csv(outHeader, which.map(outRow))
  /** The rows chosen, in the order they show: of a server's, those of them that have come. */
  def chosen: Vector[Int] =
    if (source.nonEmpty) selection().toVector.sorted.filter(i => lineOf(i).nonEmpty) else shown().filter(selection().contains)
  /** Of a table of a server's rows, those that have come, in order; of any other, the rows showing. */
  def loaded: Vector[Int] = source match {
    case Some(s) =>
      sourced()
      s.here.map(r => s.indexOf(s.keyOf(r))).filter(_ >= 0).sorted
    case None => shown()
  }

  /** The rows showing on the clipboard, tab-separated under the header: of a server's, those that have come. */
  def copy(): Unit = copied(tsv(), everyRow.size)
  /** The rows showing on the clipboard as a Markdown table. */
  def copyMarkdown(): Unit = copied(markdown(), everyRow.size)
  /** The rows chosen on the clipboard, tab-separated under the header. */
  def copySelection(): Unit = copied(tsv(chosen), chosen.size)
  /** The rows showing handed over as a CSV file (`name`.csv), a byte-order mark first so that a spreadsheet reads it
    * as UTF-8: of a server's rows, every row matching, read a page at a time into the file chosen (`exportAll`). */
  def exportCsv(): Unit = source match {
    case Some(s) => exportAll(s, name() + ".csv", "text/csv", DataTable.byteOrderMark + TableText.csvLine(outHeader),
      TableText.csvLine)
    case None => Files.download((DataTable.byteOrderMark + csv()).getBytes("UTF-8"), name() + ".csv", Some("text/csv")).start()
  }
  /** The rows showing handed over as a Markdown file (`name`.md): of a server's, every row matching. */
  def exportMarkdown(): Unit = source match {
    case Some(s) => exportAll(s, name() + ".md", "text/markdown", TableText.markdownHead(outHeader, outAligns),
      TableText.markdownLine)
    case None => Files.download(markdown().getBytes("UTF-8"), name() + ".md", Some("text/markdown")).start()
  }
  /** The rows that have come handed over as a CSV file, as they are: of a server's rows. */
  def exportLoaded(): Unit =
    Files.download((DataTable.byteOrderMark + csv(loaded)).getBytes("UTF-8"), name() + ".csv", Some("text/csv")).start()
  /** An export of every row under way stopped: the file it was writing let go. */
  def stopExporting(): Unit = if (written().nonEmpty) stopExport = true

  /** The table's tools, as its button offers them: the rows chosen copied, where some are; the rows showing copied,
    * and downloaded. Of a server's rows, the rows that have come copied and downloaded, and every row matching
    * downloaded; while that runs, a way to stop it. */
  def actions: List[MenuItem] = {
    val some = chosen
    val paged = source.nonEmpty
    (if (copies && some.nonEmpty) List(MenuItem(TableWords.copyRows(some.size), () => copySelection(),
      Icons.copy())) else Nil) ++
      (if (copies) List(MenuItem(if (paged) TableWords.copyLoaded(loaded.size) else TableWords.copy, () => copy(),
        Icons.copy()), MenuItem(if (paged) TableWords.copyLoadedMarkdown else TableWords.copyMarkdown,
        () => copyMarkdown(), MaterialIcon.Code)) else Nil) ++
      (if (copies && saves) List(MenuItem.separator) else Nil) ++
      (if (saves && written().nonEmpty) List(MenuItem(TableWords.stopExport, () => stopExporting(), MaterialIcon.Close))
      else if (saves) List(MenuItem(TableWords.exportCsv, () => exportCsv(), Icons.download()),
        MenuItem(TableWords.exportMarkdown, () => exportMarkdown(), MaterialIcon.Description)) ++
        (if (paged) List(MenuItem(TableWords.exportLoaded, () => exportLoaded(), Icons.download())) else Nil)
      else Nil)
  }

  // the rows a copy or an export takes unless it is told: those showing, or of a server's, those that have come
  private def everyRow: Vector[Int] = if (source.nonEmpty) loaded else shown()
  // the columns copied and exported, their header, a row's words and their alignments
  private def out: Vector[Int] = columns().indices.toVector.filter(c => columns()(c).exported)
  private def outHeader: Vector[String] = {
    val all = headerTexts
    out.map(c => all.lift(c).getOrElse(""))
  }
  private def outRow(i: Int): Vector[String] = {
    val all = rowTexts(i)
    out.map(c => all.lift(c).getOrElse(""))
  }
  private def outAligns: Vector[TextAlign] = out.map(alignOf)

  /** Every row of `s`'s query, in its order, read a page at a time (`PagedSource.walk`) into the file the person chose
    * (`Files.saveStream`), `head` first and a `line` a row: never held whole, how many have been written said as it
    * goes (`exporting`), and stopped by `stopExporting`, the file then let go. */
  private def exportAll(s: PagedSource[Vector[DataCell]], file: String, mime: String, head: String,
                        line: Vector[String] => String): Unit = if (written().isEmpty) {
    stopExport = false
    written @= Some(0)
    val columnsOut = out
    Files.saveStream(file, Some(mime)) { sink =>
      sink.write(head.getBytes("UTF-8")).flatMap { ok =>
        if (!ok) everyui.async.Task.pure(Left(TableWords.exportStopped): Either[String, Unit])
        else s.walk { page =>
          if (stopExport) everyui.async.Task.pure(false)
          else {
            val text = new StringBuilder
            page.foreach(r => text.append(line(columnsOut.map(c => r.lift(c).map(_.text).getOrElse("")))))
            sink.write(text.toString.getBytes("UTF-8")).map { more =>
              written @= written().map(_ + page.size)
              more && !stopExport
            }
          }
        }.map {
          case Left(why) => Left(why)
          case Right(_) => if (stopExport) Left(TableWords.exportStopped) else Right(())
        }
      }
    }.map { result =>
      val count = written().getOrElse(0)
      val stopped = stopExport
      written @= None
      stopExport = false
      result match {
        case everyui.file.SaveResult.Saved(_) => Toast.show(TableWords.exported(count), seconds = 3.0)
        case everyui.file.SaveResult.SaveFailed(why) => Toast.show(if (stopped) TableWords.exportStopped else why, seconds = 4.0)
        case _ => ()
      }
    }.start()
  }

  private def copied(text: String, count: Int): Unit = {
    Clipboard.copy(text)
    Toast.show(TableWords.copied(count), seconds = 2.0)
  }

  // ---- where the parts go, for the rows ----

  // ---- the rows, wherever they come from ----

  /** Row `id`'s cells, as many as there are columns (missing ones empty): of a server's rows, where it has come. */
  private def lineOf(id: Int): Option[Vector[DataCell]] = source match {
    case Some(s) => s.at(id)
    case None => cells().lift(id)
  }
  /** How many rows show (read in a binding, it follows them): of a server's, as many as it says there are. */
  private def rowTotal: Int = source match {
    case Some(s) =>
      sourced()
      s.count
    case None => cells().size
  }
  /** How many rows show, in their order, which row is at a place among them, and where a row is among them. */
  private def placeCount: Int = source match {
    case Some(s) => s.count
    case None => shown().size
  }
  private def idAt(place: Int): Int = if (source.nonEmpty) place else shown().lift(place).getOrElse(-1)
  private def placeOf(id: Int): Int = if (source.nonEmpty) id else shown().indexOf(id)
  /** The words drawn in column `c` of row `row` (-1 the header's), where that row is drawn and shows. */
  private[everyui] def cellWords(row: Int, c: Int): Option[RichText] = {
    val drawn: Option[Container] = if (row < 0) Option(head.get) else rowOf(row)
    drawn match {
      case Some(r: DataRow) if r.shown.get => r.cells.lift(c)
      case _ => None
    }
  }

  /** Where row `id` shows among the rows showing, for its stripe: -1 where it does not. */
  private[table] def stripeOf(id: Int): Int = if (source.nonEmpty) id else places().lift(id).getOrElse(-1)

  /** The row drawn for row `id`, where one is. */
  private def rowOf(id: Int): Option[Container] =
    if (windowed()) rowsDrawn.values.collectFirst { case w if w._1 == id && w._3.isInstanceOf[DataRow] => w._3 }
    else slots.lift(id).flatten

  // ---- a long table, or a server's rows: only the rows that show, each where it starts ----


  /** The rows that show made, and those that no longer do let go: from the place at the top of the rows' scroll to the
    * one at its foot, `overscan` more each way, each placed where the rows before it end; a server asked for what is
    * near. A row drawn and kept keeps what draws it. */
  private def fill(): Unit = if (windowed() && !takenApart && !filling) {
    filling = true
    try {
      val n = placeCount
      heights.resize(n)
      val (from, length) = band()
      val view = math.max(heights.estimate, length)
      val top = heights.rowAt(from)
      val foot = heights.rowAt(from + view)
      val first = math.max(0, top - DataTable.overscan)
      val last = math.min(n - 1, foot + DataTable.overscan)
      source.foreach(s => if (n > 0) s.showing(top, foot))
      var next: Map[Int, (Int, Option[Vector[DataCell]], Container)] = Map.empty
      var changed = false
      rowsDrawn.foreach { case (place, (id, content, drawn)) =>
        val now = if (place >= first && place <= last) idAt(place) else -1
        val line = if (now == id && now >= 0) lineOf(id).map(padded) else None
        val kept = now == id && now >= 0 && (line == content || (drawn match {
          case r: DataRow => line.exists(r.takes)
          case _ => false
        }))
        if (kept) next = next.updated(place, (id, line, drawn))
        else {
          drawn.dispose()
          changed = true
        }
      }
      var place = first
      while (place <= last && n > 0) {
        if (!next.contains(place)) {
          val id = idAt(place)
          if (id >= 0) {
            val content = lineOf(id).map(padded)
            val drawn: Container = content match {
              case Some(c) => new DataRow(this, id, c, Set.empty)
              case None => placeholder()
            }
            val at = place
            drawn.size.height.attach(h => measured(at, drawn, h))
            next = next.updated(place, (id, content, drawn))
            changed = true
          }
        }
        place += 1
      }
      rowsDrawn = next
      // what is already drawn told again how tall it is, for a measure let go as the rows changed
      rowsDrawn.foreach { case (p, (_, _, drawn)) => if (drawn.size.height() > 0.0) heights.measure(p, drawn.size.height()) }
      if (changed) body.children @= rowsDrawn.toVector.sortBy(_._1).map(_._2._3)
      placeWindow()
    } finally filling = false
  }

  /** Where what shows of the rows starts, down them, and how long it is: the rows' own scroll's, or, where the table is
    * as tall as its rows in a scroll (`page`), the part of them that scroll shows. */
  private def band(): (Double, Double) = pageScroll() match {
    case Some(p) if maxHeight() <= 0.0 =>
      // (none of it, where the page shows none: the rows by the end nearest what shows)
      val start = p.absoluteTop - rows.absoluteTop
      val all = heights.total
      val from = math.max(0.0, math.min(start, all))
      (from, math.max(0.0, math.min(all, start + p.size.height()) - from))
    case _ =>
      (rows.offset(), if (maxHeight() > 0.0) math.max(rows.size.height(), maxHeight() - headHeight()) else rows.size.height())
  }

  /** The scroll the table is in, as it comes onto the screen, followed for the rows it shows: the first up from it that
    * scrolls down (a `ScrollContainer` not a rail, a `VirtualList`), or none. */
  private def findPage(): Unit = {
    var at = parent()
    var found: Option[Component] = None
    while (found.isEmpty && at.nonEmpty) {
      at.get match {
        case s: ScrollContainer if !s.horizontal => found = Some(s)
        case l: VirtualList[?]  => found = Some(l)
        case _ => ()
      }
      at = at.flatMap(_.parent())
    }
    val same = (found, pageScroll()) match {
      case (Some(a), Some(b)) => a eq b
      case (None, None) => true
      case _ => false
    }
    unfollowPage()
    found.foreach(followPage)
    if (!same) pageScroll @= found
  }
  private def followPage(p: Component): Unit = {
    val moved: Var[Double] = p match {
      case s: ScrollContainer => s.offset
      case l: VirtualList[?]  => l.offset
      case _ => Var(0.0)
    }
    val scrolled = moved.attach(_ => fill())
    val sized = p.size.height.attach(_ => fill())
    unfollowPage = () => {
      moved.reactions -= scrolled
      p.size.height.reactions -= sized
      unfollowPage = () => ()
    }
  }
  // scrolled by `by`, where the table is as tall as its rows in a scroll: rows above what shows drawn taller or shorter
  private def pageBy(by: Double): Unit = pageScroll() match {
    case Some(s: ScrollContainer) => s.scrollBy(by)
    case Some(l: VirtualList[?] ) => l.scrollBy(by)
    case _ => rows.scrollTo(rows.offset() + by)
  }

  /** Each row drawn placed where the rows before it end, the rows as tall as they are together. */
  private def placeWindow(): Unit = {
    rowsDrawn.foreach { case (p, (_, _, drawn)) => drawn.position.top @= heights.top(p) }
    body.size.height @= heights.total
  }

  /** The row drawn at `place` measured `height` tall: where it was taken to be another height, those after it move,
    * and where it is above the top of what shows, the scroll with them, so what shows stays still. */
  private def measured(place: Int, drawn: Container, height: Double): Unit =
    if (height > 0.0 && rowsDrawn.get(place).exists(_._3 eq drawn)) {
      val above = heights.top(place) + heights.heightOf(place) <= band()._1 + 0.5
      val change = heights.measure(place, height)
      if (change != 0.0) {
        placeWindow()
        if (above) pageBy(change)
        // fewer rows may fill what shows now, or more be wanted
        Platform.later(() => fill())
      }
    }

  /** Everything drawn let go, and every measure with it. */
  private def dropWindow(): Unit = {
    rowsDrawn.values.foreach(_._3.dispose())
    rowsDrawn = Map.empty
    heights.reset(0)
    if (windowed()) body.children @= Vector.empty
  }

  // `row` as long as there are columns, a missing cell empty
  private def padded(row: Vector[DataCell]): Vector[DataCell] = {
    val n = columnCount()
    if (row.size == n) row else (0 until n).toVector.map(c => row.lift(c).getOrElse(DataCell("")))
  }

  /** A row that has not come: a grey bar in each cell, a line tall. */
  private def placeholder(): Container = new Container {
    size.width := across()
    size.height @= heights.estimate
    children ++= (0 until columnCount()).toVector.map(c => new Container {
      backgroundColor := Theme.muted().withAlpha(0.18)
      radius @= tableLook.placeholderCorner
      size.height @= math.round(style.points * 0.7).toDouble
      size.width := math.max(8.0, (columnWidth(c) - pad * 2.0) * 0.6)
      position.left := columnLeft(c) + pad
      position.top @= (heights.estimate - math.round(style.points * 0.7)) / 2.0
    })
  }

  /** The columns of a server's rows sized by the first page to come, as a long table's are by its widest cells. */
  private def sampleFirst(): Unit = source.foreach { s =>
    val rowsNow = s.here
    if (rowsNow.nonEmpty) {
      firstRows = rowsNow.map(padded)
      aligns @= (0 until columnCount()).toVector.map(alignOf)
      MeasuredFeature.withBatch(LayoutPass.batch {
        samples = DataTable.sample(firstRows.map(_.map(_.text))).map { case (i, c) =>
          (c, twin(firstRows(i)(c), c, words = false, header = false), twin(firstRows(i)(c), c, words = true, header = false))
        }
        placeTwins()
      })
    }
  }

  /** Whether row `i` gets past the filter. */
  private[table] def passes(i: Int): Boolean = {
    val pass = passing()
    i >= pass.size || pass(i)
  }

  /** Where column `c` starts, from the table's left. */
  private[table] def columnLeft(c: Int): Double = {
    val s = starts()
    val before = if (Direction.rtl()) gutter() else 0.0
    if (c >= s.size) 0.0 else before + (if (mirrored) across() - gutter() - s(c) - laidOut()(c) else s(c))
  }
  private[table] def columnWidth(c: Int): Double = laidOut().lift(c).getOrElse(0.0)
  /** Where the rule before column `c` goes. */
  private[table] def ruleAt(c: Int): Double = if (mirrored) columnLeft(c) + columnWidth(c) - 1.0 else columnLeft(c)
  // the room for column `c`'s words
  private def inner(c: Int): Double = math.max(0.0, columnWidth(c) - pad * 2.0)
  // the room the arrow takes in a header sorted by it
  private def arrowRoom(c: Int, header: Boolean): Double =
    if (header && sort().exists(_.column == c)) DataTable.arrowSize(style.points) + 2.0 else 0.0

  /** How wide a cell of column `c` is: the column's room, or its widest cell on one line where that is less; less a
    * header's arrow. */
  private[table] def cellWidth(c: Int, header: Boolean): Double =
    math.max(0.0, math.min(inner(c), most().lift(c).getOrElse(0.0) - pad * 2.0) - arrowRoom(c, header))

  /** Where a cell of column `c`, `width` wide, starts: aligned as the column within its room, after a header's arrow
    * where the columns run from the right. */
  private[table] def cellLeft(c: Int, width: Double, header: Boolean): Double = {
    val arrow = arrowRoom(c, header)
    val room = inner(c) - arrow
    val end = if (mirrored) TextAlign.Start else TextAlign.End
    val align = aligns().lift(c).getOrElse(TextAlign.Start)
    columnLeft(c) + pad + (if (mirrored) arrow else 0.0) + (if (align == TextAlign.Center) (room - width) / 2.0
      else if (align == end) room - width else 0.0)
  }

  /** Where the header's arrow goes, by column `c`'s words `width` wide. */
  private[table] def arrowLeft(c: Int, width: Double): Double =
    if (mirrored) cellLeft(c, width, header = true) - DataTable.arrowSize(style.points) - tableLook.arrowGap
    else cellLeft(c, width, header = true) + width + tableLook.arrowGap

  /** `cell` of column `c` measured out of sight with the others, on one line or a word to a line (`words`). */
  private[table] def twin(cell: DataCell, c: Int, words: Boolean, header: Boolean): RichText = {
    val shown = DataRow.runs(cell, header, look.headerWeight)
    val text = new RichText {
      whiteSpace @= (if (words) WhiteSpace.Pre else WhiteSpace.NoWrap)
      font.size @= style.points
      direction @= style.direction
      runs @= (if (words) shown.map(run => run.copy(text = DataTable.broken(run.text))) else shown)
    }
    unplaced = unplaced :+ text
    text
  }

  // the measuring cells made since, put out of sight together: one change of the children for a table's worth
  private def placeTwins(): Unit = if (unplaced.nonEmpty) {
    twins.children ++= unplaced
    unplaced = Vector.empty
  }

  /** Measuring cells let go of. */
  private[table] def letGo(texts: Vector[RichText]): Unit = if (texts.nonEmpty && !takenApart) {
    val gone = texts.toSet[Component]
    twins.children @= twins.children().filterNot(gone.contains)
    texts.foreach(_.dispose())
  }

  // each column's widest, of the header's cell and the rows' measured ones (on one line, or a word to a line), with the
  // cells' padding: a whole pixel more, so a cell given it never wraps; the header's with its arrow where the rows are
  // sorted by it
  private def widest(words: Boolean): Vector[Double] = {
    val body = if (words) bodyLeast() else bodyMost()
    val top = Option(head())
    (0 until columnCount()).toVector.map { c =>
      val heading = top.flatMap(_.measure(c, words)).map(w => math.ceil(w) + arrowRoom(c, header = true)).getOrElse(0.0)
      math.max(heading, body.lift(c).getOrElse(0.0)) + pad * 2.0
    }
  }

  // each column's widest measured cell of the rows, found from them all, read where they are and not read for the
  // asking; and the measuring cells read in their faces let go, what they read kept
  private def recount(): Unit = MeasuredFeature.withBatch {
    settle()
    val n = columnCount()
    val measured: Vector[(Int, Double, Double)] = sampled ++
      samples.map(s => (s._1, s._2.size.width.get, s._3.size.width.get)) ++ slots.flatten.flatMap(_.measures)
    def of(words: Boolean): Vector[Double] = (0 until n).toVector.map { c =>
      measured.foldLeft(0.0)((w, m) => if (m._1 != c) w else math.max(w, math.ceil(if (words) m._3 else m._2)))
    }
    bodyLeast @= of(words = true)
    bodyMost @= of(words = false)
  }

  // the measuring cells that have been read, in the faces their words are drawn in, let go and what they read kept: two
  // kept beside each cell drawn cost twice as much again as it
  private def settle(): Unit = {
    def done(t: RichText): Boolean = t.measured.known() && t.node.textMeasurable(DataTable.noted)
    val read = samples.filter(s => done(s._2) && done(s._3))
    if (read.nonEmpty) {
      sampled = sampled ++ read.map(s => (s._1, s._2.size.width.get, s._3.size.width.get))
      samples = samples.filterNot(s => read.exists(_ eq s))
    }
    letGo(read.flatMap(s => Vector(s._2, s._3)) ++ (Option(head()).toVector ++ slots.flatten).flatMap(_.settle(done)))
  }

  // ---- making the rows ----

  /** The header made for the columns, and every row again under them. */
  private def drawHead(): Unit = {
    stopEditing()
    val was = Option(head())
    val fresh = MeasuredFeature.withBatch(LayoutPass.batch {
      val row = new DataRow(this, -1, columns().map(col => DataCell(col.title, col.runs)), columns().indices.toSet)
      head @= row
      placeTwins()
      row
    })
    // a handle at each heading's end, over the header, made again with the columns
    val oldHandles = handles
    handles = columns().indices.toVector.map(handle)
    grid.children @= (fresh +: grid.children().filterNot(c => was.exists(_ eq c) || oldHandles.exists(_ eq c))) ++ handles
    oldHandles.foreach(_.dispose())
    was.foreach(_.dispose())
    val gone = slots.flatten
    slots = Vector.empty
    gone.foreach(_.dispose())
    lines.children.replaceMaking((1 until (if (look.rules) columnCount() else 1)).toVector.map(c => new Container {
      backgroundColor := Theme.border()
      position.left := ruleAt(c)
      size.width @= 1.0
      size.height := lines.size.height()
    }))
    if (was.nonEmpty) build()
  }

  /** The rows as the cells are now: a row whose cells did not change keeps what draws it. Up to `eager` rows are made
    * at once, each cell measured with its row; a longer table makes its first `lead` at once and the rest a page a
    * turn after them, and measures only the widest of each column's cells (`sample`), apart from the rows. */
  private def build(): Unit = if (source.nonEmpty) {
    // a server's rows: measured by the first page, drawn as they show
    letGo(samples.flatMap(s => Vector(s._2, s._3)))
    samples = Vector.empty
    sampled = Vector.empty
    aligns @= (0 until columnCount()).toVector.map(alignOf)
    sampleFirst()
    dropWindow()
    fill()
  } else {
    val all = cells()
    val n = columnCount()
    val content = all.map(r => (0 until n).toVector.map(c => r.lift(c).getOrElse(DataCell(""))))
    haystacks = content.map(_.map(_.text).mkString("\u0001").toLowerCase)
    aligns @= (0 until n).toVector.map(alignOf)
    val drawsAll = !windowed()
    val whole = content.size <= DataTable.eager && drawsAll
    val every = if (whole) (0 until n).toSet else Set.empty[Int]
    val old = slots
    slots = if (!drawsAll) Vector.empty
      else content.indices.toVector.map(i => old.lift(i).flatten.filter(r => r.probed == every && r.takes(content(i))))
    val kept = slots.flatten.toSet
    old.flatten.filterNot(kept.contains).foreach(_.dispose())
    letGo(samples.flatMap(s => Vector(s._2, s._3)))
    samples = Vector.empty
    sampled = Vector.empty
    if (selection().exists(_ >= content.size)) selection @= selection().filter(_ < content.size)
    if (opened().exists(_ >= content.size)) opened @= None
    // what the rows make is measured with the turn's batch (the web), as the table goes into the page, rather than read by
    // read as it is made
    MeasuredFeature.withBatch(LayoutPass.batch {
      if (!whole) samples = DataTable.sample(content.map(_.map(_.text))).map { case (i, c) =>
        (c, twin(content(i)(c), c, words = false, header = false), twin(content(i)(c), c, words = true, header = false))
      }
      if (drawsAll) content.indices.foreach(i => if (slots(i).isEmpty && (whole || i < DataTable.lead))
        slots = slots.updated(i, Some(new DataRow(this, i, content(i), every))))
      placeTwins()
      making += 1
      made @= made() + 1
    })
    if (drawsAll && slots.exists(_.isEmpty)) later(making, content)
    if (!drawsAll) fill()
  }

  // the rows not made yet, a page a turn: measured by what was made first, they measure nothing themselves
  private def later(turn: Int, content: Vector[Vector[DataCell]]): Unit =
    Platform.later(() => if (turn == making && !takenApart) {
      MeasuredFeature.withBatch(LayoutPass.batch {
        var left = DataTable.page
        var i = 0
        while (left > 0 && i < slots.size) {
          if (slots(i).isEmpty) {
            slots = slots.updated(i, Some(new DataRow(this, i, content(i), Set.empty)))
            left -= 1
          }
          i += 1
        }
        made @= made() + 1
      })
      if (slots.exists(_.isEmpty)) later(turn, content)
    })

  // the rows made, in their order
  // (only those that show, where a long table makes no more: each place's row may be another now, so every measure goes)
  private def arrange(): Unit =
    if (windowed()) {
      if (source.isEmpty) {
        heights.reset(placeCount)
        fill()
      }
    }
    else body.children @= ordered().flatMap(i => slots.lift(i).flatten)

  /** The shade over its `leftSide` edge, there while the table goes on past that edge. A finger, a click and the
    * wheel go through it to the table. */
  private def shade(leftSide: Boolean): Container = new Container {
    gradient := {
      val tint = Theme.text().withAlpha(0.18)
      val gone = tint.withAlpha(0.0)
      Some(Gradient(90.0, if (leftSide) List(GradientStop(tint, 0.0), GradientStop(gone, 1.0))
      else List(GradientStop(gone, 0.0), GradientStop(tint, 1.0))))
    }
    size.width @= tableLook.shade
    size.height := grid.size.height()
    position.top := barHeight()
    position.left := gridLeft() + (if (leftSide) 0.0 else scroll.size.width() - tableLook.shade)
    // the start shows more once scrolled from it, the end while it has not reached it
    visible := {
      val atStart = leftSide != fromRight()
      if (atStart) scroll.offset() > 0.5 else scroll.offset() < beyond() - 0.5
    }
    Gestures.passThrough(node)
  }

  // ---- the filter and the tools ----

  /** What the line over the table says of its rows: how many, or how many of how many the filter shows; of a server's,
    * how far its search has got, how many it found where it knows, else how many so far; while an export of every row
    * runs, how many it has written. Read in a binding, it follows them. */
  private def counted(): String = written() match {
    case Some(n) => TableWords.exporting(n)
    case None => source match {
      case Some(s) =>
        sourced()
        s.progress() match {
          case Some(p) => TableWords.searching(math.round(p * 100.0).toInt)
          case None => s.total() match {
            case Some(n) => TableWords.rows(n)
            case None => if (s.searching()) "" else if (s.countKnown) TableWords.rows(s.reached) else TableWords.rowsSoFar(s.reached)
          }
        }
      case None =>
        if (filter().trim.isEmpty) TableWords.rows(cells().size) else TableWords.shownOf(shown().size, cells().size)
    }
  }

  private def showBar(): Unit = if (bar.isEmpty) {
    val search = new SearchField(TableWords.filter, 220.0)
    search.value.attach(v => filter @= v)
    filter.attach(v => if (search.value() != v) search.value @= v)
    search.exitFocus(Key.ArrowDown, grid)
    val count = new TextView {
      font.size @= tableLook.countPoints
      color := Theme.muted()
      content := counted()
    }
    // an export of every row stopped from beside its count
    val stop = new everyui.component.IconButton(MaterialIcon.Close, TableWords.stopExport, () => stopExporting())
    stop.visible := written().nonEmpty
    val line = new Container {
      size.height @= tableLook.fieldHeight
    }
    line.visible := barred()
    line.size.width := size.width()
    search.size.width := math.max(120.0, math.min(240.0, size.width() - count.size.width() - tableLook.toolSize -
      tableLook.searchRoom))
    search.visible := filtering()
    search.position.left := ListRow.along(0.0, search.size.width(), line.size.width())
    count.visible := filtering() || written().nonEmpty
    // after the field, or at the start where there is none
    val countAt: Val[Double] = own(Val(if (filtering()) search.size.width() + tableLook.countGap else 0.0))
    count.position.left := ListRow.along(countAt(), count.size.width(), line.size.width())
    count.position.top := (tableLook.fieldHeight - count.size.height()) / 2.0
    stop.position.left := ListRow.along(countAt() + count.size.width() + tableLook.stopGap, stop.size.width(),
      line.size.width())
    stop.position.top := (tableLook.fieldHeight - stop.size.height()) / 2.0
    line.children ++= List(search, count, stop)
    bar = Some(line)
    children += line
    placeTools()
  }

  /** The tools' button, once it is first wanted: at the end of the line over the table where there is one, else beside
    * the header where there is room, else over the header's end; shown while the pointer is over the table or the
    * focus is in it, and always on a touch screen. */
  private def placeTools(): Unit = if (offered() && toolButton.isEmpty && (touch || near() || barred())) {
    val button = toolsButton()
    toolButton = Some(button)
    val side = tableLook.toolSize
    button.visible := offered() && (touch || barred() || near() || button.focused())
    button.position.left := {
      val width = size.width()
      if (barred()) ListRow.along(width - side, side, width)
      else if (beside()) (if (mirrored) gridLeft() - side - tableLook.toolGap else across() + tableLook.toolGap)
      else if (mirrored) gridLeft() + tableLook.toolInset
      else math.min(width, across()) - side - tableLook.toolInset
    }
    button.position.top := (if (barred()) (tableLook.fieldHeight - side) / 2.0
      else barHeight() + math.max(0.0, (headHeight() - side) / 2.0))
    children += button
  }

  private def toolsButton(): Container = new Container {
    private val glyph = new MaterialIconView(Icons.more(), tableLook.toolGlyph)
    size.width @= tableLook.toolSize
    size.height @= tableLook.toolSize
    radius @= tableLook.toolCorner
    focusable @= true
    tapSlop @= true
    tooltip := TableWords.actions
    semantics := Semantics.button(TableWords.actions)
    backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit())
      else if (event.pointer.over()) Theme.controlLit()
      else if (!barred() && !beside()) Theme.raised() else Color.Clear)
    glyph.color := (if (focusShown()) FocusLook.inkOf(Theme.text()) else if (event.pointer.over()) Theme.text()
      else Theme.muted())
    glyph.position.left := (tableLook.toolSize - glyph.size.width()) / 2.0
    glyph.position.top := (tableLook.toolSize - glyph.size.height()) / 2.0
    children += glyph
    event.click.attach { e =>
      e.consume()
      Menu.below(this, actions)
    }
  }

  // ---- the pointer and the keys ----

  // the row (-1 the header) and the column at `e`, if it is on one
  private def at(e: PointerEvent): Option[(Int, Int)] =
    rowAtY(e.y).flatMap(r => r.columnAt(e.x - r.absoluteLeft).map(c => (r.index, c)))

  // the row drawn at `y`, in the root's coordinates (the header's own above the body's)
  private def rowAtY(y: Double): Option[DataRow] = {
    val top = head().absoluteTop
    if (y >= top && y < top + headHeight()) Some(head())
    else body.children().collectFirst {
      case r: DataRow if r.shown() && y >= r.absoluteTop && y < r.absoluteTop + r.size.height() => r
    }
  }

  /** The row a hovering pointer is on (a mouse, never a finger, which rests nowhere), by its index in `cells`, where
    * rows open and are washed under it (`DataRow`): followed over the grid, so that no row listens for a pointer (one
    * that did kept its wash after a finger's tap). */
  private[table] val pointed: Var[Option[Int]] = own(Var(None))
  // where that pointer is, so that the row under it is found again as the rows scroll under it
  private var pointedY: Option[Double] = None
  private var pointing = false
  private def point(y: Option[Double]): Unit = {
    pointedY = y
    val now = y.flatMap(rowAtY).map(_.index).filter(_ >= 0)
    if (now != pointed()) pointed @= now
  }
  private def heedPointed(): Unit = if (!pointing) {
    pointing = true
    grid.event.pointer.move.attach(e => point(if (e.finger) None else Some(e.y)))
    grid.event.pointer.leave.attach(_ => point(None))
    grid.event.pointer.down.attach(e => if (e.finger) point(None))
    rows.offset.attach(_ => if (pointedY.nonEmpty) point(pointedY))
  }
  // followed once rows open
  opening.attach(on => if (on) heedPointed())
  if (opening()) heedPointed()

  private def clicked(e: PointerEvent): Unit = at(e).foreach { case (row, c) =>
    ringShown @= false
    cursor @= ((row, c))
    // a second click on the same cell soon after the first edits it, where it can be (the first chose its row), before
    // the words it selects on the web are asked about
    val now = Platform.ticks()
    val twice = row >= 0 && lastClick.exists(l => l._1 == row && l._2 == c && now - l._3 < DataTable.doubleClick)
    lastClick = if (twice) None else Some((row, c, now))
    if (twice && edits(row, c)) edit(row, c)
    else if (row < 0) {
      if (!resizing && (!Platform.selectsText() || Platform.selectedText().isEmpty)) sortBy(c)
    }
    // the end of a drag across words selects them, and chooses nothing
    else if (!Platform.selectsText() || Platform.selectedText().isEmpty) {
      if (e.shift && (anchor.nonEmpty || opening())) {
        chooseTo(row)
        if (anchor.isEmpty) anchor = Some(row)
      }
      // where rows open, a plain click or a finger's tap opens, and the shortcut with it chooses
      else if (opening() && !e.primary) {
        anchor = Some(row)
        open(row)
      }
      else {
        // a finger's tap adds or takes away, as Ctrl or Command does, on a touch laptop as on a phone
        val toggles = e.primary || e.finger || touch
        if (toggles) selection @= (if (selection().contains(row)) selection() - row else selection() + row)
        else selection @= (if (selection() == Set(row)) Set.empty else Set(row))
        anchor = Some(row)
      }
    }
  }

  /** Row `row` opened (its index in `cells`; of a server's rows, its place), as a click on it opens it: it is the
    * row open (`opened`) and `onOpen` hears it. Nothing where rows open nothing. */
  def open(row: Int): Unit = onOpen().foreach { f =>
    opened @= Some(row)
    f(row)
  }

  // the rows from the last chosen to `row`, as they show
  private def chooseTo(row: Int): Unit = {
    val from = placeOf(anchor.getOrElse(row))
    val to = placeOf(row)
    if (from >= 0 && to >= 0) selection @= (math.min(from, to) to math.max(from, to)).map(idAt).filter(_ >= 0).toSet
  }

  /** This table's keys (`DataTable.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[DataTable.KeyCtx] = DataTable.keys.derive()

  // what the keys do with `k` on the table, which shows its ring for them
  private def keysOn(k: KeyEvent): Option[() => Unit] = keys.find(k, new DataTable.KeyCtx(this, k)).map(act => () => {
    act()
    ringShown @= true
  })

  /** What the command `id` of the table's keys (`DataTable.keys`) does, pressed as `k`, if anything: the arrows, Home,
    * End and the page keys move between the cells, Space and Enter choose (or sort, on the header), Escape lets the
    * choice go, Alt with the arrow along widens or narrows the column the keys are in, and the shortcut's A and C
    * choose every row showing and copy. */
  private[table] def keyed(id: String, k: KeyEvent): Option[() => Unit] = {
    val (row, c) = cursor()
    // where the keys are among the rows showing, how many there are, and the row at a place (of a server's rows, any
    // place, come or not)
    val count = placeCount
    val at = if (row < 0) -1 else placeOf(row)
    def order(place: Int): Int = idAt(place)
    def go(r: Int, col: Int, extend: Boolean = false): Option[() => Unit] = Some(() => {
      if (extend && anchor.isEmpty) anchor = Some(if (row >= 0) row else r)
      cursor @= ((r, math.max(0, math.min(columnCount() - 1, col))))
      if (extend) chooseTo(r)
      reveal()
    })
    // the arrow along the columns, as the table's words run: Right, or Left where they run from the right
    def along(right: Boolean): Boolean = right != mirrored
    def wider(by: Boolean): Option[() => Unit] =
      Some(() => resize(c, columnWidth(c) + (if (by) TableHeader.step else -TableHeader.step)))
    def sideways(on: Boolean): Option[() => Unit] =
      if (on && c < columnCount() - 1) go(row, c + 1) else if (!on && c > 0) go(row, c - 1) else None
    def down(extend: Boolean): Option[() => Unit] = if (at < count - 1) go(order(at + 1), c, extend) else None
    def up(extend: Boolean): Option[() => Unit] =
      if (at > 0) go(order(at - 1), c, extend) else if (at == 0 && !extend) go(-1, c) else None
    def pageDown(extend: Boolean): Option[() => Unit] =
      if (at < count - 1) go(order(math.min(count - 1, math.max(0, at) + DataTable.pageKeys)), c, extend) else None
    def pageUp(extend: Boolean): Option[() => Unit] =
      if (at > 0) go(order(math.max(0, at - DataTable.pageKeys)), c, extend) else None
    id match {
      // F2 edits the cell the keys are on, where it can be
      case "table.edit" => if (row >= 0 && edits(row, c)) Some(() => edit(row, c)) else None
      // the menu key or Shift+F10 opens the row's menu on the cell the keys are on, where it has one
      case "table.menu" =>
        if (menus && row >= 0 && menuFor(rowRef(row, Some(c))).nonEmpty) Some(() => openMenu(row, Some(c))) else None
      case "table.copy" =>
        // words selected with the pointer are the browser's to copy
        if (!copies || (Platform.selectsText() && Platform.selectedText().nonEmpty)) None
        else if (chosen.nonEmpty) Some(() => copySelection())
        else if (row >= 0) Some(() => {
          Clipboard.copy(rowTexts(row).lift(c).getOrElse(""))
          Toast.show(TableWords.copiedCell, seconds = 2.0)
        })
        else None
      case "table.selectAll" => Some(() => selection @= (if (source.nonEmpty) loaded else shown()).toSet)
      case "table.top" => if (count > 0) go(order(0), c) else None
      case "table.bottom" => if (count > 0) go(order(count - 1), c) else None
      // Alt with the arrow along makes the column the keys are in wider or narrower, as its handle's drag does
      case "table.widerRight" => wider(along(right = true))
      case "table.widerLeft" => wider(along(right = false))
      case "table.down" => down(extend = false)
      case "table.extendDown" => down(extend = true)
      case "table.up" => up(extend = false)
      case "table.extendUp" => up(extend = true)
      case "table.right" => sideways(along(right = true))
      case "table.left" => sideways(along(right = false))
      case "table.pageDown" => pageDown(extend = false)
      case "table.extendPageDown" => pageDown(extend = true)
      case "table.pageUp" => pageUp(extend = false)
      case "table.extendPageUp" => pageUp(extend = true)
      case "table.rowStart" => if (c > 0) go(row, 0) else None
      case "table.rowEnd" => if (c < columnCount() - 1) go(row, columnCount() - 1) else None
      case "table.sort" => if (row < 0) Some(() => sortBy(c)) else None
      case "table.open" => if (at >= 0 && opening()) Some(() => {
        anchor = Some(row)
        open(row)
      }) else None
      case "table.choose" => if (at >= 0) Some(() => {
        selection @= (if (selection().contains(row)) selection() - row else selection() + row)
        anchor = Some(row)
      }) else None
      case "table.clear" => if (selection().nonEmpty) Some(() => selection @= Set.empty) else None
      case _ => None
    }
  }

  // ---- edits pending, and a row's menu ----

  // the rows drawn, wherever they are made
  private def drawnRows: Iterable[DataRow] =
    slots.flatten ++ rowsDrawn.values.collect { case (_, _, r: DataRow) => r }

  /** Where something `width` wide goes at the rows' start: their left, or their right where the columns run from it. */
  private[table] def rowStart(width: Double): Double = if (mirrored) across() - width else 0.0

  /** Whether row `row` has an edit pending, of its own or of a cell's. */
  def pending(row: Int): Boolean = rowStates().contains(row) || cellStates().keysIterator.exists(_._1 == row)

  /** The row menu opened on row `row` (on its cell of `column`, where it was): the rows chosen where it is one of
    * them, in the order they show, else it alone. */
  def rowRef(row: Int, column: Option[Int] = None): RowRef =
    RowRef(row, if (selection().contains(row)) chosen else Vector(row), column)

  /** What the menu opened as `ref` says offers: the app's entries (`rowMenu`), then, where the app reverts
    * (`onRevert`), Revert cell for a cell it was opened on with an edit, and Revert row (or N rows) for those of its
    * rows with any. */
  def menuFor(ref: RowRef): List[MenuItem] = {
    val own = rowMenu().map(_(ref)).getOrElse(Nil)
    val reverts = onRevert().toList.flatMap { revert =>
      val cell = ref.column.filter(c => cellStates().contains((ref.row, c))).map(c =>
        MenuItem(TableWords.revertCell, () => revert(Revert(ref.row, Some(c))), Icons.undo()))
      val edited = ref.rows.filter(pending)
      val rows = if (edited.isEmpty) None else Some(MenuItem(TableWords.revertRows(edited.size),
        () => edited.foreach(r => revert(Revert(r))), Icons.undo()))
      cell.toList ++ rows.toList
    }
    own ++ (if (own.nonEmpty && reverts.nonEmpty) List(MenuItem.separator) else Nil) ++ reverts
  }

  /** Row `row`'s menu opened, on its cell of `column` where given (the one the keys are on, else the first), as the
    * menu key does: under that cell, the keys moved to it. Whether it had anything to offer. */
  def openMenu(row: Int, column: Option[Int] = None): Boolean = {
    val c = column.getOrElse(if (cursor()._1 == row) cursor()._2 else 0)
    cursor @= ((row, c))
    reveal()
    val left = grid.absoluteLeft + columnLeft(c)
    val top = rowOf(row).map(r => r.absoluteTop + r.size.height()).getOrElse(grid.absoluteTop + headHeight())
    showMenu(rowRef(row, Some(c)), items => Menu.at(left, top, items))
  }

  // the menu `ref` says put up by `put`, where it offers anything
  private def showMenu(ref: RowRef, put: List[MenuItem] => Unit): Boolean = {
    val items = menuFor(ref)
    if (items.nonEmpty) put(items)
    items.nonEmpty
  }

  // the pointer's asking for a row's menu heard, and the ⋮ made, once the table has a menu for its rows
  private var menus = false
  private def offerMenus(): Unit = if (!menus && (rowMenu().nonEmpty || onRevert().nonEmpty)) {
    menus = true
    // the secondary button or a finger held on a row: its menu at the pointer, the keys moved to the cell (the choice
    // left as it is); one with nothing to offer leaves the page's own menu
    val asked = (e: PointerEvent) => at(e).filter(_._1 >= 0).foreach { case (row, c) =>
      if (showMenu(rowRef(row, Some(c)), items => Menu.at(e.x, e.y, items))) {
        e.consume()
        ringShown @= false
        cursor @= ((row, c))
      }
    }
    grid.event.pointer.menu.attach(asked)
    // (on Android the rows' scroll holds the touch, and so hears the finger held: see the tap's)
    if (onAndroid) rows.event.pointer.menu.attach(asked)
    if (!touch) rowButton()
  }

  /** The ⋮ at the end of the row the pointer is over, which drops its menu: beside the table where there is room,
    * else over the end of its last column. Only where a pointer hovers; a finger holds the row for its menu. */
  private def rowButton(): Unit = {
    val over: Var[Option[Int]] = own(Var(None))
    grid.event.pointer.move.attach(e => if (!e.finger) {
      val now = at(e).map(_._1).filter(_ >= 0)
      if (now != over()) over @= now
    })
    val side = tableLook.rowButton
    val button: Container = new Container {
      private val glyph = new MaterialIconView(Icons.more(), tableLook.rowGlyph)
      size.width @= side
      size.height @= side
      radius @= tableLook.rowButtonCorner
      tapSlop @= true
      tooltip := TableWords.rowActions
      semantics := Semantics.button(TableWords.rowActions)
      backgroundColor := (if (event.pointer.over()) Theme.controlLit() else Theme.raised())
      glyph.color := (if (event.pointer.over()) Theme.text() else Theme.muted())
      glyph.position.left := (side - glyph.size.width()) / 2.0
      glyph.position.top := (side - glyph.size.height()) / 2.0
      children += glyph
      event.click.attach { e =>
        e.consume()
        over().foreach(row => showMenu(rowRef(row), items => Menu.below(this, items)))
      }
    }
    // the row's middle, where it is drawn and shows within the rows' scroll
    val top: Val[Option[Double]] = own(Val(over().flatMap(rowOf).map { r =>
      barHeight() + headHeight() + r.position.top() - rows.offset() + (r.size.height() - side) / 2.0
    }.filter { t =>
      val from = barHeight() + headHeight()
      t >= from - 1.0 && t + side <= from + rows.size.height() + 1.0
    }))
    button.visible := top().nonEmpty && near() && (rowMenu().nonEmpty || over().exists(pending))
    button.position.top := top().getOrElse(0.0)
    button.position.left := {
      if (beside()) (if (mirrored) gridLeft() - side - tableLook.toolGap else across() + tableLook.toolGap)
      else if (mirrored) gridLeft() + tableLook.toolInset + (if (Direction.rtl()) gutter() else 0.0)
      else gridLeft() + scroll.size.width() - gutter() - side - tableLook.toolInset
    }
    children += button
  }

  /** Row `row` as a record: a table of two columns, each of this table's columns a row of its name and the row's value
    * there, read-only, the edits pending on the row drawn as they are here (a changed cell's on its line, the row's
    * own on every line). As the row is now: made again for a row changed. Of a server's rows, one that has come. */
  def record(row: Int): DataTable = {
    val line = lineOf(row).map(padded).getOrElse(Vector.empty)
    val heads = columns()
    val wide = size.width()
    val view = new DataTable(Vector(DataColumn(TableWords.column), DataColumn(TableWords.value)),
      heads.indices.toVector.map(c => Vector(DataCell(heads(c).title, heads(c).runs),
        line.lift(c).getOrElse(DataCell("")))), style, wide)
    view.cellStates @= cellStates().collect { case ((r, c), s) if r == row => ((c, 1), s) }
    view.rowStates @= rowStates().get(row).map(s => heads.indices.map(_ -> s).toMap).getOrElse(Map.empty)
    view.name @= name()
    view
  }

  // ---- the columns' widths ----

  /** Column `c` made `width` wide, as the person dragged it (`widths`). */
  def resize(c: Int, width: Double): Unit = if (c >= 0 && c < columnCount())
    widths @= widths() + (keyOf(c) -> math.max(DataTable.narrowest, width))

  /** Column `c` as wide as its widest cell on one line, of those measured (the widest of the rows, of a server's those
    * of its first page), its heading's among them: what a double-click on its handle does. */
  def fit(c: Int): Unit = most().lift(c).foreach(w => resize(c, w))

  /** Every column as the table shares its width again. */
  def resetWidths(): Unit = widths @= Map.empty

  /** The handle at column `c`'s heading's end (its left, where the columns run from the right): dragged, the column is
    * as wide as the drag says; a double-click fits it to its cells. Its clicks are its own, never a sort. */
  private def handle(c: Int): Container = new Container {
    size.width @= DataTable.grip
    size.height := headHeight()
    position.left := (if (mirrored) columnLeft(c) - DataTable.grip / 2.0 else columnLeft(c) + columnWidth(c) - DataTable.grip / 2.0)
    this.cursor @= "col-resize"
    private var lastAt = -1.0
    event.click.attach { e =>
      e.consume()
      val now = Platform.ticks()
      if (now - lastAt < DataTable.doubleClick) {
        lastAt = -1.0
        fit(c)
      }
      else lastAt = now
    }
    event.pointer.down.attach { e =>
      if (e.button == PointerEvent.PrimaryButton) {
        e.consume()
        val from = e.x
        val was = columnWidth(c)
        Pointers.track(m => {
          resizing = true
          resize(c, was + (if (mirrored) from - m.x else m.x - from))
        }, _ => Platform.later(() => resizing = false))
      }
    }
  }

  // ---- typing over a cell ----

  /** Whether cell `c` of row `row` can be typed over: the table `editable`, the column too, and the row come. */
  def edits(row: Int, c: Int): Boolean =
    editable() && row >= 0 && columns().lift(c).exists(_.editable) && lineOf(row).nonEmpty

  /** Cell `c` of row `row` typed over in place, where it can be (`edits`): a field over it with its words, chosen to
    * be typed over. Enter, or leaving it, keeps what was typed where `commit` takes it (and `edited` hears it), and
    * shows why where it will not; Escape keeps the words it had. Words not changed are nothing to commit. */
  def edit(row: Int, c: Int): Unit = if (edits(row, c)) {
    stopEditing()
    cursor @= ((row, c))
    reveal()
    val before = rowTexts(row).lift(c).getOrElse("")
    val editor = new everyui.list.RowEditor(before)
    editor.visible := rowOf(row).nonEmpty
    editor.position.left := columnLeft(c)
    editor.size.width := math.max(tableLook.toolSize * 2.0, columnWidth(c))
    editor.position.top := headHeight() + rowOf(row).map(_.position.top()).getOrElse(0.0) - rows.offset()
    editor.size.height := math.max(tableLook.editHeight, rowOf(row).map(_.size.height()).getOrElse(0.0))
    var done = false
    def finish(text: String, left: Boolean): Unit = if (!done) {
      if (text == before) close()
      else {
        val change = CellEdit(row, c, before, text)
        commit()(change).map {
          case None =>
            close()
            take(change)
            edited @= change
          case Some(why) =>
            editor.error @= why
            if (!left) editor.start()
        }.start()
      }
    }
    def close(): Unit = if (!done) {
      done = true
      editing = None
      grid.children -= editor
      editor.dispose()
      grid.focus()
    }
    editor.submitted.attach(t => finish(t, left = false))
    editor.left.attach(t => finish(t, left = true))
    editor.cancelled.attach(_ => close())
    editing = Some(() => close())
    grid.children += editor
    editor.start()
  }

  /** The cell being typed over left as it was, where one is. */
  def stopEditing(): Unit = editing.foreach(stop => stop())

  // what was typed taken in: into the row's cell, in the table's own rows or in the source's (where its key is unchanged)
  private def take(change: CellEdit): Unit = source match {
    case Some(s) => s.at(change.row).foreach(r => s.replace(padded(r).updated(change.column, DataCell(change.text))))
    case None => cells().lift(change.row).foreach { r =>
      cells @= cells().updated(change.row, padded(r).updated(change.column, DataCell(change.text)))
    }
  }

  /** The cell the keys are on brought into view: its row down the rows, its column across the table. */
  private def reveal(): Unit = {
    val (row, c) = cursor()
    // (where only the rows that show are made, where the row starts whether it is drawn or not)
    val reach: Option[(Double, Double)] =
      if (windowed()) Some(placeOf(row)).filter(_ >= 0).map(p => (heights.top(p), heights.heightOf(p)))
      else slots.lift(row).flatten.map(r => (r.position.top(), r.size.height()))
    reach.foreach { case (top, tall) =>
      if (top < rows.offset()) rows.scrollTo(top)
      else if (top + tall > rows.offset() + rows.size.height()) rows.scrollTo(top + tall - rows.size.height())
    }
    // how far along the scroll the column starts, from the scroll's own start
    val along = if (fromRight()) across() - columnLeft(c) - columnWidth(c) else columnLeft(c)
    if (along < scroll.offset()) scroll.scrollTo(along)
    else if (along + columnWidth(c) > scroll.offset() + scroll.size.width())
      scroll.scrollTo(along + columnWidth(c) - scroll.size.width())
  }

  override def focus(): Unit = grid.focus()

  override def kind: String = "DataTable"
}

object DataTable {
  /** What a table's key commands act on: the table, and the press. */
  final class KeyCtx(val table: DataTable, val event: KeyEvent)

  private def command(id: String, word: String, chords: String*): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), c => c.table.keyed(id, c.event))

  /** Every table's keys (`everyui.seam.Keys`): F2 edits the cell the keys are on ("table.edit"), the menu key or
    * Shift+F10 opens its row's menu ("table.menu"), the primary modifier with C copies ("table.copy") and with A
    * chooses every row ("table.selectAll"), Ctrl with Home or End goes to the first or the last row ("table.top",
    * "table.bottom"), Alt with Right or Left widens or narrows the column ("table.widerRight", "table.widerLeft": the
    * arrow along the columns as the table's words run), the arrows move between the cells ("table.down", "table.up",
    * "table.right", "table.left"; Shift with Up or Down choosing as it goes, "table.extendDown"), as do the page keys
    * ("table.pageDown", "table.extendPageDown") and Home and End along the row ("table.rowStart", "table.rowEnd"),
    * Enter or Space sorts by the column on the header ("table.sort"), opens a row where the table opens rows
    * ("table.open") or chooses it ("table.choose"), and Escape lets the choice go ("table.clear"). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("table.edit", "keys.edit", "F2", "Shift+F2"),
    command("table.menu", "keys.menu", "ContextMenu", "Shift+ContextMenu", "Shift+F10"),
    command("table.copy", "keys.copy", "Primary+C", "Primary+Shift+C"),
    command("table.selectAll", "selectAll", "Primary+A", "Primary+Shift+A"),
    command("table.top", "keys.first", "Ctrl+Home", "Ctrl+Shift+Home"),
    command("table.bottom", "keys.last", "Ctrl+End", "Ctrl+Shift+End"),
    command("table.widerRight", "keys.widerRight", "Alt+ArrowRight"),
    command("table.widerLeft", "keys.widerLeft", "Alt+ArrowLeft"),
    command("table.down", "keys.down", "ArrowDown"),
    command("table.extendDown", "keys.extendDown", "Shift+ArrowDown"),
    command("table.up", "keys.up", "ArrowUp"),
    command("table.extendUp", "keys.extendUp", "Shift+ArrowUp"),
    command("table.right", "keys.right", "ArrowRight", "Shift+ArrowRight"),
    command("table.left", "keys.left", "ArrowLeft", "Shift+ArrowLeft"),
    command("table.pageDown", "keys.pageDown", "PageDown"),
    command("table.extendPageDown", "keys.extendPageDown", "Shift+PageDown"),
    command("table.pageUp", "keys.pageUp", "PageUp"),
    command("table.extendPageUp", "keys.extendPageUp", "Shift+PageUp"),
    command("table.rowStart", "keys.rowStart", "Home", "Shift+Home"),
    command("table.rowEnd", "keys.rowEnd", "End", "Shift+End"),
    command("table.sort", "keys.sort", "Enter", "Space", "Shift+Enter", "Shift+Space"),
    command("table.open", "keys.activate", "Enter", "Shift+Enter"),
    command("table.choose", "keys.toggle", "Enter", "Space", "Shift+Enter", "Shift+Space"),
    command("table.clear", "keys.clearChoice", "Escape", "Shift+Escape"))

  /** How many rows a table makes, and measures, at once: a longer one makes its first `lead` and the rows of the cells
    * it measures (the widest of each column, `sample`) at once, and the rest a `page` a turn after them. */
  val eager: Int = 60
  val lead: Int = 12
  val page: Int = 16
  /** How many rows a Markdown table has before it is given a height of its own to scroll its rows in (`MarkdownTable`). */
  val virtualAfter: Int = 400
  /** How many rows a table has before it makes only the rows that show, where they are more than show at once: a short
    * table (a chat's answer's) is made whole, and scrolls nowhere within itself. */
  val windowAfter: Int = 15
  // what a measuring cell's faces arriving tells: nothing, as it is measured again then anyway
  private[table] val noted: () => Unit = () => ()
  /** How many more rows a table makes each way beyond those that show, so a scroll finds them made. */
  val overscan: Int = 8
  /** How soon a second click on a cell after the first is a double-click, in ms, and how tall the field a cell is typed
    * over in is at least. */
  val doubleClick: Double = 400.0
  /** How wide a column's resize handle is, and the narrowest a column is dragged. */
  val grip: Double = 6.0
  val narrowest: Double = 32.0
  val editHeight: Double = 28.0
  /** How long after the last key a filter's words go to a server, in seconds. */
  val searchWait: Double = 0.3
  /** What a CSV file starts with, so a spreadsheet reads it as UTF-8. */
  val byteOrderMark: String = "﻿"
  /** How far Page Up and Page Down move. */
  val pageKeys: Int = 10

  /** How tall a row of one line is taken to be before it is drawn, in `style`. */
  def lineHeight(style: DataTableStyle): Double = math.ceil(style.points * 1.2 + style.look.down * 2.0)

  /** A table of a server's rows, a page at a time: `source`'s rows of cells, under `columns`. Searched where the source
    * can be (`PagedSource.searchable`), sorted by the headings it can sort by (`PagedSource.sortable`), and drawn the
    * rows that show at a time; `maxHeight` is the room its rows scroll in.
    * {{{
    *   val rows = new PagedSource[Vector[DataCell]](_.head.text, pageSize = 200, paging = Paging.InOrder)(request =>
    *     reader.page(request.cursor, request.query, request.live, request.progress))
    *   rows.searchable @= true
    *   val table = DataTable.paged(columns, rows)
    *   table.maxHeight := panel.size.height() - 48.0
    * }}} */
  def paged(columns: Vector[DataColumn], source: PagedSource[Vector[DataCell]], style: DataTableStyle = DataTableStyle(),
            width: => Double = 600.0): DataTable =
    new DataTable(columns, Vector.empty, style, width, Some(source))
  /** How wide a shade is at an edge the table goes on past. */
  val shadeWidth: Double = 18.0
  /** The room kept for the page's scrollbar beside rows that scroll. */
  val gutter: Double = 12.0
  /** How big the tools' button is. */
  val toolSize: Double = 26.0
  /** How big a row's ⋮ is, at the end of the row the pointer is over (`rowMenu`). */
  val rowButtonSize: Double = 22.0

  object defaults {
    /** The sizes every table's own controls are drawn at (`DataTableLook`): EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val look: Policy[DataTableLook] = new Policy(DataTableLook.fromTokens)
  }

  /** A table of `rows` of words under `columns`. */
  def apply(columns: Vector[DataColumn], rows: Vector[Vector[String]]): DataTable =
    new DataTable(columns, rows.map(_.map(DataCell(_))))

  /** A table of `items`, a row each: each column with what it shows of an item.
    * {{{
    *   DataTable.of(personas)(DataColumn("Persona") -> (_.name), DataColumn("Conversations") -> (_.count.toString))
    * }}} */
  def of[T](items: Seq[T])(columns: (DataColumn, T => String)*): DataTable =
    new DataTable(columns.toVector.map(_._1), items.toVector.map(item => columns.toVector.map(c => DataCell(c._2(item)))))

  /** How big a header's sort arrow is beside words of `points`. */
  def arrowSize(points: Double): Double = math.round(points * 1.05).toDouble

  /** `text` with a line break for each space or tab, so that measured it is as wide as its widest word. */
  def broken(text: String): String = text.replace(' ', '\n').replace('\t', '\n')

  /** The cells of a long table measured for its columns' widths, as (row, column): of each column the four with the
    * most characters and the four with the longest words. */
  def sample(rows: Vector[Vector[String]]): Vector[(Int, Int)] = {
    val columns = rows.foldLeft(0)((n, r) => math.max(n, r.size))
    (0 until columns).toVector.flatMap { c =>
      val texts = rows.map(_.lift(c).getOrElse(""))
      val lengths = texts.map(_.length)
      val words = texts.map(longestWord)
      (top(lengths, 4) ++ top(words, 4)).distinct.map(i => (i, c))
    }
  }

  // the indices of the `k` largest of `values`, the first of equals first: a pass over them, not a sort
  private def top(values: Vector[Int], k: Int): Vector[Int] = {
    var best = Vector.empty[Int]
    values.indices.foreach { i =>
      if (best.size < k || values(i) > values(best.last)) {
        val at = best.indexWhere(j => values(i) > values(j))
        best = (if (at < 0) best :+ i else best.patch(at, Vector(i), 0)).take(k)
      }
    }
    best
  }

  // how many characters the longest word of `text` has
  private def longestWord(text: String): Int = {
    var longest = 0
    var run = 0
    var i = 0
    while (i < text.length) {
      if (text.charAt(i).isWhitespace) run = 0
      else {
        run += 1
        if (run > longest) longest = run
      }
      i += 1
    }
    longest
  }
}
