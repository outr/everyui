package everyui.markdown

import everyui.log.AnsiText

/** Markdown as plain prose, for a clipboard's text flavour (`Clipboard.copyMarkdown`): what reads well pasted where
  * there are no styles. Paragraphs, headings and quotes are their words, a blank line between each; the marks of bold,
  * slant and code go; a list's items start "- " or "1. ", a list inside an item stood in under its words; a link is
  * its words and where it goes, "docs (https://…)", or only where it goes where those are its words; a code block is
  * its lines as they are (a terminal's output without its escapes, `CodeBlockView.plain`), or what the app says of it
  * where it draws that language itself (`Markdown.blocks`' `spoken`: "Bar chart: Revenue by region, 3 months"); a
  * rule is the blank line it stands for; a table is a line to a row, its cells apart by tabs.
  *
  * With `breaks`, a line break in the text is a line break, as a chat's messages have it (`MessageMarkdown`). Without
  * `hrefs`, a link is its words alone, where it goes only where it has no words of its own: as `spoken` reads it.
  *
  * {{{
  *   MarkdownPlain("**Hi**, see [the docs](https://x.io).\n\n- one\n- two") == "Hi, see the docs (https://x.io).\n\n- one\n- two"
  * }}} */
object MarkdownPlain {
  /** `markdown` parsed and made plain text. */
  def apply(markdown: String, breaks: Boolean = false, hrefs: Boolean = true): String =
    blocks(Markdown.parse(markdown), breaks, hrefs)

  /** `markdown` as a screen reader is given it (a chat's message, `Transcript.said`): its words as `apply` makes them,
    * its line breaks kept, a link its words alone and a terminal's escapes taken out wherever they are, a code block's
    * and the prose's alike (`AnsiText.unescaped`). Words with no Markdown in them are said as they are. */
  def spoken(markdown: String): String = AnsiText.unescaped(apply(markdown, breaks = true, hrefs = false))

  /** `list` as plain text, a blank line between blocks. */
  def blocks(list: List[MdBlock], breaks: Boolean = false, hrefs: Boolean = true): String =
    joined(list, breaks, hrefs, "\n\n")

  /** `content` as plain text: the words of a paragraph, a heading or a cell. */
  def inlines(content: List[MdInline], breaks: Boolean = false, hrefs: Boolean = true): String =
    content.map(i => piece(i, breaks, hrefs)).mkString

  private def joined(list: List[MdBlock], breaks: Boolean, hrefs: Boolean, between: String): String =
    list.map(b => block(b, breaks, hrefs)).filter(_.nonEmpty).mkString(between)

  private def block(b: MdBlock, breaks: Boolean, hrefs: Boolean): String = b match {
    case MdBlock.ParagraphList(content) => inlines(content, breaks, hrefs)
    case MdBlock.Heading(_, content) => inlines(content, breaks, hrefs)
    case MdBlock.CodeBlock(language, code, _) => fence(language, code)
    case MdBlock.Html(source) => trimEnd(source)
    case MdBlock.Quote(inside) => blocks(inside, breaks, hrefs)
    case MdBlock.BulletList(ordered, start, tight, items) =>
      val between = if (tight) "\n" else "\n\n"
      var out: List[String] = Nil
      var n = start
      items.foreach { it =>
        val mark = if (ordered) n.toString + ". " else "- "
        out = indented(mark + task(it), joined(it.blocks, breaks, hrefs, between)) :: out
        n += 1
      }
      out.reverse.mkString(between)
    case MdBlock.Rule => ""
    case MdBlock.TableBlock(_, header, rows) =>
      (if (header.isEmpty) rows else header :: rows).map(r => r.map(c => inlines(c, breaks, hrefs)).mkString("\t"))
        .mkString("\n")
    case MdBlock.Definitions(_) => ""
  }

  /** A code block in `language` as plain text: what the app says of it, where it draws one of that language itself and
    * says (`Markdown.blocks`' `spoken`), else its lines as they read (`CodeBlockView.plain`). */
  def fence(language: String, code: String): String = Markdown.blocks.spoken(language) match {
    case Some(spoken) => trimEnd(spoken(code))
    case None => trimEnd(CodeBlockView.plain(language, code))
  }

  /** A task's box before its item's words: ☑ ticked, ☐ not; nothing for an item that is not a task. */
  def task(it: MdItem): String = it.task match {
    case Some(true) => "☑ "
    case Some(false) => "☐ "
    case None => ""
  }

  /** `text` less the line breaks at its end. */
  def trimEnd(text: String): String = {
    var end = text.length
    while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) end -= 1
    text.substring(0, end)
  }

  // `body` after `mark`, its lines past the first stood in as far as the mark is wide (a blank line left blank)
  private def indented(mark: String, body: String): String = {
    var pad = ""
    while (pad.length < mark.length) pad = pad + " "
    mark + body.split("\n", -1).toList.zipWithIndex.map { l =>
      if (l._2 == 0 || l._1.isEmpty) l._1 else pad + l._1
    }.mkString("\n")
  }

  private def piece(i: MdInline, breaks: Boolean, hrefs: Boolean): String = i match {
    case MdInline.Text(t) => t
    case MdInline.Emphasis(c) => inlines(c, breaks, hrefs)
    case MdInline.Strong(c) => inlines(c, breaks, hrefs)
    case MdInline.Strike(c) => inlines(c, breaks, hrefs)
    case MdInline.CodeSpan(code) => code
    case MdInline.Hyperlink(href, _, c) =>
      val words = inlines(c, breaks, hrefs)
      if (words.trim.isEmpty || words == href || "mailto:" + words == href) href.stripPrefix("mailto:")
      else if (!hrefs) words
      else words + " (" + href + ")"
    case MdInline.Picture(src, _, alt) => if (alt.isEmpty) src else alt
    case MdInline.SoftBreak => if (breaks) "\n" else " "
    case MdInline.HardBreak => "\n"
    case MdInline.Tag(source) => if (MdInline.underline(source)) "" else source
    case MdInline.Pending(source) => source
  }
}
