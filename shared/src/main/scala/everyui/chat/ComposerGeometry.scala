package everyui.chat

import everyui.theme.Theme

/** How a composer is laid out (`Composer.defaults.geometry`): the height of its line, its card's padding narrow and
  * wide, the room about its field's words, its card's corners narrow and wide, and the gaps between its controls.
  * EveryUI's own follows the app's tokens (`fromTokens`: `Theme.density`, a field's corner in `Theme.shape`). */
final case class ComposerGeometry(lineHeight: Double, padCompact: Double, padWide: Double, fieldPad: Double,
                                  cornerCompact: Double, cornerWide: Double, gap: Double, tight: Double)

object ComposerGeometry {
  /** EveryUI's own under the tokens as they are: a 40 line, 6 and 8 of padding, 10 about the words, corners of 18 and
    * 20, gaps of 6 and 4. */
  def fromTokens: ComposerGeometry = {
    val room = Theme.density()
    ComposerGeometry(lineHeight = room.of(40.0), padCompact = room.of(6.0), padWide = room.of(8.0),
      fieldPad = room.of(10.0), cornerCompact = Theme.shape().corner(Theme.shape().field, 18.0),
      cornerWide = Theme.shape().corner(Theme.shape().field, 20.0), gap = room.of(6.0), tight = room.of(4.0))
  }
}
