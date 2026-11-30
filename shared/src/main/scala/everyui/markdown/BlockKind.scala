package everyui.markdown

/** What a block of a `MarkdownView` is, as its actions are given for it (`MarkdownBlock.kind`, `BlockAction`): a
  * paragraph, a heading, code, a quote, a list, a table, or raw HTML (shown as the text it is). A rule, and the link
  * definitions that show nothing, have no actions. */
enum BlockKind {
  case Paragraph, Heading, Code, Quote, List, Table, Html
}
