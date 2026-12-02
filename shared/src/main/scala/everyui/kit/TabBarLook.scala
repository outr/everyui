package everyui.kit

import everyui.theme.Theme

/** The sizes a `TabBar` and its tabs are drawn at (`TabBar.defaults.look`): the bar's height and the divider's room, a
  * tab's room either side of its row and the gap between its parts, its label's points, its lead's sizes (an avatar,
  * an icon), its close button's glyph and plate, and the "+"'s width, plate and glyph. `fromTokens` is EveryUI's own,
  * the companions' values under the app's `Theme.density` and `Theme.typeScale`. */
final case class TabBarLook(height: Double, divider: Double, tabPad: Double, tabGap: Double, points: Double,
                            face: Double, glyph: Double, closeGlyph: Double, addWidth: Double, addPlate: Double,
                            addGlyph: Double, closePlate: Double = TabClose.plate)

object TabBarLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: TabBarLook = {
    val room = Theme.density()
    val words = Theme.typeScale()
    TabBarLook(
      height = room.of(TabBar.height),
      divider = room.of(TabBar.divider),
      tabPad = room.of(TabItem.padH),
      tabGap = room.of(6.0),
      points = words.size(words.body, 16.0),
      face = room.of(TabItem.face),
      glyph = room.of(18.0),
      closeGlyph = room.of(16.0),
      addWidth = room.of(TabAdd.width),
      addPlate = room.of(TabAdd.plate),
      addGlyph = room.of(TabAdd.glyph),
      closePlate = room.of(TabClose.plate))
  }
}
