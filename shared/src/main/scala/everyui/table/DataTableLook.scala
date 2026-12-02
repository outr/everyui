package everyui.table

import everyui.kit.SearchField
import everyui.theme.Theme

/** The sizes a `DataTable`'s own controls are drawn at (`DataTable.defaults.look`), beside what its style's
  * `TableLook` says of its cells: the tools' button (its size, corner, glyph, its gap from the table and its inset over
  * the header), a row's ⋮ (its size, corner and glyph), the shades at its edges, the line over it (the filter field's
  * height, the gap under the line, the room kept beside the field, the gaps before the count and the stop button, and
  * the count's points), the gap between a heading's words and its sort arrow, the corner of the grey bars of a row not
  * come yet, and the least height of the field a cell is typed over in. Read once by each table, never in a binding.
  * `fromTokens` is EveryUI's own, the companion's values under the app's `Theme.density`, `Theme.shape` (the buttons
  * as buttons) and `Theme.typeScale`. */
final case class DataTableLook(toolSize: Double, toolCorner: Double, toolGlyph: Double, toolGap: Double,
                               toolInset: Double, rowButton: Double, rowButtonCorner: Double, rowGlyph: Double,
                               shade: Double, fieldHeight: Double, barGap: Double, searchRoom: Double,
                               countGap: Double, stopGap: Double, countPoints: Double, arrowGap: Double,
                               placeholderCorner: Double, editHeight: Double)

object DataTableLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: DataTableLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    DataTableLook(
      toolSize = room.of(DataTable.toolSize),
      toolCorner = shape.corner(shape.button, 6.0),
      toolGlyph = room.of(18.0),
      toolGap = room.of(6.0),
      toolInset = room.of(3.0),
      rowButton = room.of(DataTable.rowButtonSize),
      rowButtonCorner = shape.corner(shape.button, 5.0),
      rowGlyph = room.of(16.0),
      shade = room.of(DataTable.shadeWidth),
      fieldHeight = SearchField.defaults.look().height,
      barGap = room.of(8.0),
      searchRoom = room.of(24.0),
      countGap = room.of(10.0),
      stopGap = room.of(4.0),
      countPoints = words.size(words.small, 12.5),
      arrowGap = room.of(2.0),
      placeholderCorner = shape.of(3.0),
      editHeight = room.of(DataTable.editHeight))
  }
}
