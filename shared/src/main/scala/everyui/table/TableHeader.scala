package everyui.table

import everyui.component.{Component, Container, MaterialIconView, TextView}
import everyui.component.types.{FontWeight, Semantics, TextAlign}
import everyui.event.{Key, KeyEvent, PointerEvent}
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.list.{ListRow, Pointers}
import everyui.keymap.Chord
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** The headings of a `VirtualTable`: each column's title, an arrow on the one it is sorted by, a click to sort by one
  * that sorts (up, down, then not at all), and a handle at each column's end that a pointer drags to widen it. Over a
  * column of tick boxes, one that chooses every row or none, and shows which (a dash where only some are). The
  * headings follow the table's columns as they change. */
class TableHeader[T](table: VirtualTable[T]) extends Container {
  private var made: Vector[(GridColumn[T], Container)] = Vector.empty
  // a drag on a handle that ends over its heading is not a click on it
  private var resized = false

  /** The headings, in the order the columns show. */
  def cells: Vector[Container] = made.map(_._2)

  private def heading(column: GridColumn[T]): Container = {
    val key = column.key
    val gl = table.gridLook
    val title = new TextView {
      content @= column.title
      font.size @= gl.headerPoints
      font.weight @= FontWeight.SemiBold
      color := Theme.muted()
    }
    // the room the arrow takes beside the title, with its gap
    val sortRoom = gl.sortArrow + gl.sortGap
    val arrow = new MaterialIconView(gl.sortUp, gl.sortArrow) {
      icon := (if (table.sort().exists(s => s.column == key && !s.ascending)) gl.sortDown else gl.sortUp)
      color := Theme.accent()
      visible := table.sort().exists(_.column == key)
    }
    val handle = new Container {
      size.width @= TableHeader.grip
      cursor @= "col-resize"
    }
    new Container {
      size.width := table.widthOf(key)
      size.height := TableHeader.this.size.height()
      visible := table.widthOf(key) > 0.0
      position.left := ListRow.along(table.startOf(key) - table.scrollX(), size.width(), TableHeader.this.size.width())
      // at the end, the arrow before the title (at the start where the column is too narrow for both)
      private def atEnd: Boolean =
        column.align == TextAlign.End && size.width() >= title.size.width() + gl.inset * 2.0 + sortRoom
      title.position.left := ListRow.along(if (atEnd) size.width() - gl.inset - title.size.width() else gl.inset,
        title.size.width(), size.width())
      title.position.top := (size.height() - title.size.height()) / 2.0
      arrow.position.left := ListRow.along(if (atEnd) size.width() - gl.inset - title.size.width() - sortRoom
        else gl.inset + title.size.width() + gl.sortGap, gl.sortArrow, size.width())
      arrow.position.top := (size.height() - gl.sortArrow) / 2.0
      handle.size.height := size.height()
      handle.position.left := ListRow.along(size.width() - TableHeader.grip, TableHeader.grip, size.width())
      size.width.attach(w => clipTo(w, size.height()))
      size.height.attach(h => clipTo(size.width(), h))
      children ++= List(title, arrow, handle)
      if (column.sorts) {
        cursor @= "pointer"
        event.click.attach(_ => if (!resized) table.sortBy(key))
      }
      // a column header to a screen reader, saying how the rows are sorted by it
      semantics := Semantics("columnheader", sort = table.sort().filter(_.column == key)
        .map(s => if (s.ascending) "ascending" else "descending").getOrElse(""))
      private val sortIt = () => if (column.sorts) table.sortBy(key)
      keyed(this, Some(key), sortIt)
      override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(this, Some(key), sortIt, e)
      override def keysListed: List[everyui.keymap.Command] = listedOn(this, Some(key), sortIt)
      handle.event.click.attach(_.consume())
      handle.event.pointer.down.attach { e =>
        if (e.button == PointerEvent.PrimaryButton) {
          e.consume()
          val from = e.x
          val was = table.widths()
          resized = false
          Pointers.track(m => {
            resized = true
            table.resize(key, was, if (Direction.rtl()) from - m.x else m.x - from)
          }, _ => everyui.render.Platform.later(() => resized = false))
        }
      }
    }
  }

  /** A heading the keys reach (not where a remote moves the focus): Left and Right to the heading beside it, Down into
    * the rows, Space doing what a click does (sorting, or choosing every row), and, on a column's heading, Alt with
    * Left or Right making the column narrower or wider by `TableHeader.step`. */
  private def keyed(cell: Container, column: Option[String], act: () => Unit): Unit = {
    cell.focusable @= !Platform.remoteNavigation()
    // a click on it (to sort) leaves the focus where it was, in the rows
    cell.clickLeavesFocus = true
    // lit while the keys have it, as its table's lighting says (`VirtualList.lighting`), in the focus look
    cell.backgroundColor :=
      (if (table.list.lighting().litOn(cell)) FocusLook.fillOf(Theme.controlLit()) else everyui.Color.Clear)
    // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
    cell.event.key.down.attach(e => keysOn(cell, column, act, e).foreach(f => f()))
  }

  /** This header's keys (`TableHeader.keys`), to rebind, unbind or add to here alone: its headings'. */
  val keys: Keys[TableHeader.KeyCtx] = TableHeader.keys.derive()

  private def keysOn(cell: Container, column: Option[String], act: () => Unit, e: KeyEvent): Option[() => Unit] =
    keys.find(e, new TableHeader.KeyCtx(this, cell, column, act, e))
  private def listedOn(cell: Container, column: Option[String], act: () => Unit): List[everyui.keymap.Command] =
    keys.listed(new TableHeader.KeyCtx(this, cell, column, act, KeyEvent(Key.Other, "")))

  // the heading `by` along from `cell` given the focus, where there is one
  private[table] def beside(cell: Container, by: Int): Unit = {
    val shown = cells.filter(c => c.visible() && c.focusable())
    val to = shown.indexWhere(_ eq cell) + by
    if (to >= 0 && to < shown.size) shown(to).focus()
  }
  private[table] def widen(column: String, by: Double): Unit = table.resize(column, table.widths(), by)
  private[table] def toRows(): Unit = table.list.focus()

  // over the tick boxes: every row, none, or some
  private def checkAll(): Container = {
    val key = VirtualTable.checkKey
    val gl = table.gridLook
    val box = new MaterialIconView(gl.unchecked, gl.checkGlyph) {
      icon := {
        val chosen = table.chosenCount
        if (chosen == 0) gl.unchecked
        else if (chosen >= table.list.count && table.list.count > 0) gl.checked
        else MaterialIcon.IndeterminateCheckBox
      }
      color := (if (table.chosenCount > 0) Theme.accent() else Theme.muted())
    }
    new Container {
      size.width := table.widthOf(key)
      size.height := TableHeader.this.size.height()
      visible := table.widthOf(key) > 0.0
      position.left := ListRow.along(table.startOf(key) - table.scrollX(), size.width(), TableHeader.this.size.width())
      box.position.left := (size.width() - gl.checkGlyph) / 2.0
      box.position.top := (size.height() - gl.checkGlyph) / 2.0
      cursor @= "pointer"
      children += box
      event.click.attach(_ => table.toggleAll())
      semantics := Semantics.checkbox(Words.selectAll, table.list.count > 0 && table.chosenCount >= table.list.count)
      keyed(this, None, () => table.toggleAll())
      override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(this, None, () => table.toggleAll(), e)
      override def keysListed: List[everyui.keymap.Command] = listedOn(this, None, () => table.toggleAll())
    }
  }

  private def build(columns: Vector[GridColumn[T]]): Unit = {
    val before = made
    made = columns.map { column =>
      before.find(_._1 == column).getOrElse((column, if (column.key == VirtualTable.checkKey) checkAll() else heading(column)))
    }
    val gone = before.filterNot(m => made.exists(_._1 == m._1))
    if (gone.nonEmpty || made != before) {
      children @= made.map(_._2) :+ rule
      gone.foreach(_._2.dispose())
    }
  }

  size.height @= table.gridLook.headerHeight
  backgroundColor := Theme.surface()
  private val rule: Component = new Container {
    size.height @= 1.0
    size.width := TableHeader.this.size.width()
    position.top := TableHeader.this.size.height() - 1.0
    backgroundColor := Theme.border()
  }
  build(table.shown())
  follow(table.shown, (c: Vector[GridColumn[T]]) => build(c))
  size.width.attach(w => clipTo(w, size.height()))

  override def kind: String = "TableHeader"
}

object TableHeader {
  /** What a header's key commands act on: the header, the heading the keys are on, its column (none on the tick box
    * over them), what a click on it does, and the press. */
  final class KeyCtx(val header: TableHeader[?], val cell: Container, val column: Option[String], val act: () => Unit,
                     val event: KeyEvent)

  private def command(id: String, word: String, chords: String*)(run: KeyCtx => Option[() => Unit]): KeyCommand[KeyCtx] =
    new KeyCommand[KeyCtx](id, () => Words(word), chords.toList.map(Chord.parse), run)

  /** Every table header's keys (`everyui.seam.Keys`), on a heading the keys reach: Alt with the arrow the words run
    * towards widens its column by `step` ("header.wider"), with the other narrows it ("header.narrower"), Space does what
    * a click does ("header.sort": sorts, or chooses every row), Down goes into the rows ("header.rows"), and the arrows
    * along go to the heading beside it ("header.next", "header.previous"). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    command("header.wider", "keys.wider", "Alt+Onward")(c => c.column.map(k => () => c.header.widen(k, step))),
    command("header.narrower", "keys.narrower", "Alt+Backward")(c => c.column.map(k => () => c.header.widen(k, -step))),
    command("header.sort", "keys.sort", "Space")(c => Some(c.act)),
    command("header.rows", "keys.down", "ArrowDown")(c => Some(() => c.header.toRows())),
    command("header.next", "keys.next", "Onward")(c => Some(() => c.header.beside(c.cell, 1))),
    command("header.previous", "keys.previous", "Backward")(c => Some(() => c.header.beside(c.cell, -1))))

  val height: Double = 30.0
  /** How wide a column's resize handle is. */
  val grip: Double = 6.0
  /** How far Alt with Left or Right widens or narrows a column, in pixels. */
  val step: Double = 16.0
}
