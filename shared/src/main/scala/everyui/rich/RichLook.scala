package everyui.rich

import everyui.Color
import everyui.theme.Theme

/** How a rich document is drawn: its words' size and face, their colours, and the colours a link, code and a quote are
  * picked out in. From the theme by default (`RichLook.themed`).
  *
  * `lineBox`, where it is more than 0, is the height of a box a line of words sits at the middle of (a composer's line,
  * 40): the words are given room above and below, part of the editor's height, so one line is that tall with its middle
  * at the box's, and as more lines grow it the last is as far from the bottom as the one line was, level with what is
  * placed by it (a composer's Send), as a field's last line is. 0, the default, gives the words no room of their own. */
case class RichLook(size: Double, family: String, text: Color, muted: Color, accent: Color, codeBackground: Color,
                    quoteBar: Color, selection: Color, lineBox: Double = 0.0)

object RichLook {
  /** The height of a paragraph's line, as a multiple of its words' size. */
  val lineSpan: Double = 1.5
  /** The theme's, at `size` (by default EveryUI's own under the app's `Theme.typeScale`). */
  def themed(size: Double = Theme.typeScale().size(Theme.typeScale().body, 15.0)): RichLook = {
    RichLook(size, Theme.family(), Theme.text(), Theme.muted(), Theme.accentText(), Theme.control(), Theme.border(),
      Theme.accent().withAlpha(0.3))
  }
}
