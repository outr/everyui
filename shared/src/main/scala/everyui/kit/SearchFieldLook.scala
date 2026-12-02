package everyui.kit

import everyui.theme.Theme

/** The sizes a `SearchField` is drawn at (`SearchField.defaults.look`): its height and corner, the room before its
  * words (the magnifier's) and after them (the ×'s), its glyphs' size and how far in from its ends they sit, its words'
  * points and the height of the platform's field in it. `fromTokens` is EveryUI's own, the companion's values under
  * the app's `Theme.shape` (a field's corner), `Theme.density` and `Theme.typeScale`. */
final case class SearchFieldLook(height: Double, corner: Double, lead: Double, trail: Double, glyph: Double,
                                 glyphInset: Double, points: Double, line: Double)

object SearchFieldLook {
  /** EveryUI's own look under the tokens as they are. */
  def fromTokens: SearchFieldLook = {
    val shape = Theme.shape()
    val room = Theme.density()
    val words = Theme.typeScale()
    SearchFieldLook(
      height = room.of(SearchField.height),
      corner = shape.corner(shape.field, 8.0),
      lead = room.of(SearchField.lead),
      trail = room.of(SearchField.trail),
      glyph = room.of(18.0),
      glyphInset = room.of(10.0),
      points = words.size(words.body, 14.0),
      line = room.of(20.0))
  }
}
