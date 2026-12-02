package everyui.markdown

import everyui.emoji.CustomEmoji
import everyui.theme.Theme
import reactify.*

/** What a paragraph's runs read that can change (`MarkdownRuns`), each colour as a run takes it: a code span's wash, a
  * link's colour, a mention's colour and wash, the app's own emoji, and the family code is set in
  * (`Theme.monoFamily`). */
private[markdown] final case class RunsLook(code: String, link: String, mention: String, wash: String,
                                            emoji: Vector[CustomEmoji], mono: String)

private[markdown] object RunsLook {
  /** The look the runs have now, made again only as something it reads changes (the theme, the app's emoji, the code's
    * family): each colour written out once for every run that takes it, and what keeps a paragraph's runs
    * (`ParagraphRuns`) makes them all again as it changes. */
  lazy val now: Val[RunsLook] = Val(RunsLook(MarkdownRuns.hex(MarkdownView.codeBackground()),
    MarkdownView.link().toHex, MarkdownView.mention().toHex, MarkdownView.mentionWash().toHexAlpha, CustomEmoji.all(),
    Theme.monoFamily()))
}
