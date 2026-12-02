package everyui.component

import everyui.Color
import everyui.component.types.{Live, WhiteSpace}
import everyui.theme.Theme

/** A boxed message `width` wide, tinted in `tone` (an error in the theme's danger, a notice in its accent). It wraps,
  * grows to fit, and follows what it reads. What it says is read out by a screen reader as it comes and as it
  * changes (`liveRegion`): politely, or at once with `liveRegion @= Live.Assertive` (an error that stops the user). */
class Notice(text: => String, tone: => Color, width: Double) extends Container {
  // its room about the words (`Theme.density`), read as it is made
  private val pad = Theme.density().of(12.0)
  private val words = new TextView {
    whiteSpace @= WhiteSpace.Normal
    size.width @= width - pad * 2.0
    font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
    color := tone
    position.left @= pad
    position.top @= pad
    content := text
  }
  size.width @= width
  size.height := words.size.height() + pad * 2.0
  radius @= Theme.shape().corner(Theme.shape().card, 8.0)
  backgroundColor := tone.withAlpha(0.12)
  borderWidth @= 1.0
  borderColor := tone.withAlpha(0.5)
  liveRegion @= Live.Polite
  children += words
}
