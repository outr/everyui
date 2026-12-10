package everyui.markdown

import everyui.Color
import everyui.theme.Theme

/** How a `MarkdownView` sets its text: the body's size in points, code's, the headings' sizes as multiples of the
  * body's (`#` first), the gap between blocks, how far a list's items stand in, and the tallest a picture is drawn.
  * Colours come from the theme (`MarkdownView` names them) unless the app gives the words' own (`textColor`, and
  * `codeSpanColor` for code spans): an app that wants its words dimmer gives them a dimmer colour, which draws them
  * sharp where an opacity below 1 fades the whole view. How a table is drawn is `MarkdownView.tableLook`'s. Its sizes
  * start as EveryUI's own under the app's `Theme.typeScale` and `Theme.density`, as it is made.
  *
  * `textColor` is the colour of every word but a link's and a mention's, which keep their own: paragraphs, headings,
  * lists and their marks, a quote's words (the theme's quieter `Theme.muted` there otherwise) and a table's cells; none
  * (the default) is the theme's, `Theme.text`, as it always was. `codeSpanColor` is the colour of a code span's words, on
  * its wash; none (the default) is the words' around it, `textColor` where it is given. A code block keeps its
  * highlighting's colours, in the theme's palette, whichever is given.
  *
  * {{{
  *   new MarkdownView(text, MarkdownStyle(points = 13, codePoints = 12, textColor = Some(Theme.muted()),
  *     codeSpanColor = Some(Theme.muted())))
  * }}} */
case class MarkdownStyle(points: Double = Theme.typeScale().size(Theme.typeScale().body, 15.0),
                         codePoints: Double = Theme.typeScale().size(Theme.typeScale().small, 13.0),
                         headings: List[Double] = List(1.6, 1.36, 1.18, 1.06, 1.0, 0.92),
                         spacing: Double = Theme.density().of(12.0),
                         indent: Double = Theme.density().of(24.0),
                         imageHeight: Double = 480.0,
                         textColor: Option[Color] = None,
                         codeSpanColor: Option[Color] = None) {
  /** The size of a heading of `level`, 1 to 6. */
  def heading(level: Int): Double = points * headings(math.max(0, math.min(headings.size - 1, level - 1)))

  /** The colour of words drawn in it, quieter in a quote (`quiet`): `textColor` where it is given, else the theme's,
    * `Theme.muted` in a quote and `Theme.text` elsewhere. Read where it is bound, so the theme's follows a change of
    * theme. */
  def wordsColor(quiet: Boolean): Color = textColor match {
    case Some(c) => c
    case None => if (quiet) Theme.muted() else Theme.text()
  }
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
