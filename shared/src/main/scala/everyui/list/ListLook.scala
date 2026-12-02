package everyui.list

import everyui.theme.Theme

/** The sizes a `VirtualList` and its plain rows are drawn at (`VirtualList.defaults.look`): a row's height unless the
  * list says, the room before a row's words, their points, the room a `RowLabel` leaves after its words and its badge,
  * between a badge and its tail and after its icon, the gap between a row's two lines, the height of the bar a row
  * still to come shows, and how far a rename's field starts before a row's words and stops short of its end.
  * `fromTokens` is EveryUI's own, the companions' values under the app's `Theme.density` and `Theme.typeScale`. Read
  * once by a list and by each row as it is made. */
final case class ListLook(rowHeight: Double, inset: Double, points: Double, labelPad: Double, tailGap: Double,
                          iconGap: Double, lineGap: Double, placeholderBar: Double, editBefore: Double,
                          editAfter: Double)

object ListLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: ListLook = {
    val room = Theme.density()
    val words = Theme.typeScale()
    ListLook(
      rowHeight = room.of(VirtualList.rowHeight),
      inset = room.of(ListRow.inset),
      points = words.size(words.body, 14.0),
      labelPad = room.of(RowLabel.pad),
      tailGap = room.of(RowLabel.tailGap),
      iconGap = room.of(10.0),
      lineGap = room.of(2.0),
      placeholderBar = room.of(10.0),
      editBefore = room.of(6.0),
      editAfter = room.of(4.0))
  }
}
