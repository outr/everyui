package everyui.rich

import everyui.Color
import everyui.theme.Theme

/** How a rich document is drawn: its words' size and face, their colours, and the colours a link, code and a quote are
  * picked out in. From the theme by default (`RichLook.themed`). */
case class RichLook(size: Double, family: String, text: Color, muted: Color, accent: Color, codeBackground: Color,
                    quoteBar: Color, selection: Color)

object RichLook {
  /** The theme's, at `size` (by default EveryUI's own under the app's `Theme.typeScale`). */
  def themed(size: Double = Theme.typeScale().size(Theme.typeScale().body, 15.0)): RichLook = {
    RichLook(size, Theme.family(), Theme.text(), Theme.muted(), Theme.accentText(), Theme.control(), Theme.border(),
      Theme.accent().withAlpha(0.3))
  }
}
