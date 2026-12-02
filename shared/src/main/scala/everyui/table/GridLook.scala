package everyui.table

import everyui.font.MaterialIcon
import everyui.list.VirtualList
import everyui.theme.{Icons, Theme}

/** The sizes and glyphs a `VirtualTable`, its header and its cells are drawn at (`VirtualTable.defaults.look`): the
  * header's height and points, its sort arrow's size and gap and the tick boxes' size; a text cell's and a menu cell's
  * points, a menu cell's box (height, corner, room before its words, room for its arrow, the arrow's size, its distance
  * from the box's end and from its top); the grey bar of a row not come yet (height, corner); the sideways scroll bar
  * (height, corner, the room it takes and how far up from the foot it sits); and the sort arrows' and tick boxes'
  * glyphs. Read once by each table (`VirtualTable.gridLook`) and each cell that needs it, never in a binding.
  * `fromTokens` is EveryUI's own under the app's `Theme.density`, `Theme.typeScale`, `Theme.shape` (a menu cell's box
  * as a field) and `Icons`. */
final case class GridLook(headerHeight: Double, headerPoints: Double, sortArrow: Double, sortGap: Double,
                          checkGlyph: Double, textPoints: Double, menuPoints: Double, menuHeight: Double,
                          menuCorner: Double, menuPad: Double, menuRoom: Double, menuGlyph: Double,
                          menuGlyphEnd: Double, menuGlyphTop: Double, placeholderHeight: Double,
                          placeholderCorner: Double, barTall: Double, barCorner: Double, barRoom: Double,
                          barFoot: Double, sortUp: MaterialIcon, sortDown: MaterialIcon, checked: MaterialIcon,
                          unchecked: MaterialIcon, inset: Double)

object GridLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: GridLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    GridLook(
      headerHeight = room.of(TableHeader.height),
      headerPoints = words.size(words.small, 12.0),
      sortArrow = room.of(14.0),
      sortGap = room.of(4.0),
      checkGlyph = room.of(18.0),
      textPoints = words.size(words.small, 13.0),
      menuPoints = words.size(words.small, 12.5),
      menuHeight = room.of(22.0),
      menuCorner = shape.corner(shape.field, 4.0),
      menuPad = room.of(8.0),
      menuRoom = room.of(30.0),
      menuGlyph = room.of(18.0),
      menuGlyphEnd = room.of(20.0),
      menuGlyphTop = room.of(2.0),
      placeholderHeight = room.of(10.0),
      placeholderCorner = shape.of(5.0),
      barTall = room.of(6.0),
      barCorner = shape.of(3.0),
      barRoom = room.of(8.0),
      barFoot = room.of(7.0),
      sortUp = Icons.sortUp(),
      sortDown = Icons.sortDown(),
      checked = Icons.checked(),
      unchecked = Icons.unchecked(),
      // a cell's words set in as a list row's are, so a table lines up with a list beside it
      inset = VirtualList.defaults.look().inset)
  }
}
