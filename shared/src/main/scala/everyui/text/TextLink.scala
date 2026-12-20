package everyui.text

/** A link in a paragraph of runs, as found under the pointer (`RichText.linkAt`, `MarkdownView.linkAt`,
  * `ListPoint.link`): where it goes (`href`), all its words (`text`: a link wrapped over lines, or drawn in runs of
  * several looks, is one) and what it says as the pointer rests on it (`title`: its own, or the app's words for it,
  * `Link.describe`; empty for none). */
case class TextLink(href: String, text: String, title: String = "")
