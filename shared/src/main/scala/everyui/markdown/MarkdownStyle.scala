package everyui.markdown

import everyui.theme.Theme

/** How a `MarkdownView` sets its text: the body's size in points, code's, the headings' sizes as multiples of the
  * body's (`#` first), the gap between blocks, how far a list's items stand in, and the tallest a picture is drawn.
  * Colours come from the theme (`MarkdownView` names them); how a table is drawn is `MarkdownView.tableLook`'s. Its
  * sizes start as EveryUI's own under the app's `Theme.typeScale` and `Theme.density`, as it is made. */
case class MarkdownStyle(points: Double = Theme.typeScale().size(Theme.typeScale().body, 15.0),
                         codePoints: Double = Theme.typeScale().size(Theme.typeScale().small, 13.0),
                         headings: List[Double] = List(1.6, 1.36, 1.18, 1.06, 1.0, 0.92),
                         spacing: Double = Theme.density().of(12.0),
                         indent: Double = Theme.density().of(24.0),
                         imageHeight: Double = 480.0) {
  /** The size of a heading of `level`, 1 to 6. */
  def heading(level: Int): Double = points * headings(math.max(0, math.min(headings.size - 1, level - 1)))
}

object MarkdownStyle {
  /** Smaller, for a chat's bubbles, under the app's tokens as they are when it is asked for: one kept for as long as
    * they stay as they are, so every bubble shares it. */
  def compact: MarkdownStyle = {
    val words = Theme.typeScale()
    val room = Theme.density()
    if (compactMade == null || !(compactWords eq words) || !(compactRoom eq room)) {
      compactMade = MarkdownStyle(points = words.size(words.body, 14.0), codePoints = words.size(words.small, 12.5),
        spacing = room.of(9.0), indent = room.of(20.0))
      compactWords = words
      compactRoom = room
    }
    compactMade
  }
  private var compactMade: MarkdownStyle = null
  private var compactWords: everyui.theme.TypeScale = null
  private var compactRoom: everyui.theme.Density = null
}
