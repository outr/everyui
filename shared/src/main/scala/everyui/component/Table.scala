package everyui.component

import everyui.Color
import everyui.kit.Mirror
import everyui.layout.VerticalLayout
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** Rows of `T` under a header, each column at its width. A row brightens under the pointer or the focus and
  * reports a click. */
class Table[T](columns: List[TableColumn[T]], onRow: T => Unit = (_: T) => ()) extends Container {
  val rows: Var[List[T]] = own(Var(Nil))
  // its sizes (`Theme.density`) and its rows' corner, read as it is made
  private val rowLeast: Double = Theme.density().of(40.0)
  private val rowPad: Double = Theme.density().of(10.0)
  private val rowCorner: Double = Theme.shape().of(6.0)
  private val cellStart: Double = Theme.density().of(12.0)

  private val header = new Container {
    size.width := Table.this.size.width()
    size.height @= Theme.density().of(36.0)
    children ++= place(columns.map(c => TextView(c.title, Theme.typeScale().size(Theme.typeScale().small, 12.0),
      Theme.muted())))
  }
  private val body = new Container {
    size.width := Table.this.size.width()
    layout @= Some(VerticalLayout(Theme.density().of(2.0)))
    size.height := contentHeight
  }

  layout @= Some(VerticalLayout(0.0))
  size.width @= columns.map(_.width).sum
  size.height := contentHeight
  children ++= List(header, body)
  rows.attach { all =>
    body.children.clear()
    body.children ++= all.map(row)
  }

  private def row(value: T): Container = new Container {
    size.width := Table.this.size.width()
    size.height := math.max(rowLeast, contentHeight() + rowPad)
    radius @= rowCorner
    focusable @= true
    backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.raised())
      else if (event.pointer.over()) Theme.raised() else Color.Clear)
    children ++= place(columns.map(_.cell(value)))
    event.click.attach(_ => onRow(value))
  }

  /** Each cell at its column's start, a little down from the row's top; mirrored in a right-to-left language. */
  private def place(cells: List[Component]): List[Component] = {
    var left = cellStart
    cells.zipWithIndex.map { case (cell, i) =>
      val at = left
      Mirror.place(cell, () => size.width(), () => at)
      cell.position.top @= rowPad
      left = left + columns(i).width
      cell
    }
  }
}
