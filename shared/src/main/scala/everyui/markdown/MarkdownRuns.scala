package everyui.markdown

import everyui.emoji.CustomEmoji
import everyui.text.TextRun

/** A paragraph's pieces as the runs a `RichText` draws: emphasis slanted, strong bold, strikethrough struck, code in
  * the monospaced face on its wash, links in the link colour and underlined, and a mention of one of `mentions`
  * (`Mentions`) in the mention colour on its wash, outside code and links. A hard break starts a new line and a
  * picture stands on a line of its own (`MdPart`). */
private[markdown] object MarkdownRuns {
  /** The lines of `content`, set at `points` with `weight` as the words' own; with `breaks`, each line break of the
    * text starts a new line too, as a chat's messages have it; "@" and one of `mentions` drawn as a mention, and as a
    * link to the name where it is `pressable` (`Mentions.href`); a code span's words in `code` (`codeColor`), or in the
    * words' own colour where it is "". */
  def parts(content: List[MdInline], points: Double, weight: Int, breaks: Boolean = false,
            mentions: Set[String] = Set.empty, pressable: Boolean = false,
            look: RunsLook = RunsLook.now(), code: String = "", underlined: Int = 0): List[MdPart] = {
    val out = new MarkdownRuns(points, breaks, mentions, pressable, look, code, underlined)
    out.add(content, TextRun("", weight = weight))
    out.done()
  }

  /** How many underlines are open after `content` (`<u>` and `</u>`, `MdInline.underline`), `from` open before it: where
    * a paragraph's lines are made a stretch at a time (`ParagraphRuns`), what the next stretch starts with. */
  def underlinedAfter(content: List[MdInline], from: Int): Int = {
    var open = from
    var rest = content
    while (rest.nonEmpty) {
      rest.head match {
        case MdInline.Tag(source) if source == "<u>" => open += 1
        case MdInline.Tag(source) if source == "</u>" => if (open > 0) open -= 1
        case MdInline.Emphasis(inside) => open = underlinedAfter(inside, open)
        case MdInline.Strong(inside) => open = underlinedAfter(inside, open)
        case MdInline.Strike(inside) => open = underlinedAfter(inside, open)
        case MdInline.Hyperlink(_, _, inside) => open = underlinedAfter(inside, open)
        case _ => ()
      }
      rest = rest.tail
    }
    open
  }

  /** The links in `content`: each one's words and where it goes. */
  def links(content: List[MdInline]): List[(String, String)] = found(content, Nil).reverse

  /** The links of a paragraph's `pieces`, as `links` gives them, read where they are (by index, not as a list). */
  def linksIn(pieces: MdPieces): List[(String, String)] = {
    var all: List[(String, String)] = Nil
    val w = pieces.walk(0)
    while (w.more) all = foundIn(w.next(), all)
    all.reverse
  }

  // the links in `content` before `out`, last first (in a loop: a paragraph's words are looked through at every token)
  private def found(content: List[MdInline], out: List[(String, String)]): List[(String, String)] = {
    var all = out
    var rest = content
    while (rest.nonEmpty) {
      all = foundIn(rest.head, all)
      rest = rest.tail
    }
    all
  }

  // the links in `piece` before `out`, last first
  private def foundIn(piece: MdInline, out: List[(String, String)]): List[(String, String)] = piece match {
    case MdInline.Hyperlink(href, _, inside) => (MdInline.plain(inside), href) :: out
    case MdInline.Emphasis(inside) => found(inside, out)
    case MdInline.Strong(inside) => found(inside, out)
    case MdInline.Strike(inside) => found(inside, out)
    case _ => out
  }

  /** `c` as a run's colour: `#rrggbb` where it is whole, as it always was, and `#rrggbbaa` where it is not (a code
    * span's wash over a picture, `MarkdownView.codeBackground`), which the web and Android read. */
  def hex(c: everyui.Color): String = if (c.alpha >= 1.0) c.toHex else c.toHexAlpha

  /** The colour a code span's words are drawn in under `style` (`MarkdownStyle.codeSpanColor`), as a run takes it, or ""
    * for the words' own colour around it, as it always was. */
  def codeColor(style: MarkdownStyle): String = style.codeSpanColor match {
    case Some(c) => hex(c)
    case None => ""
  }

}

/** Runs gathered a line at a time (`MarkdownRuns.parts`), `underlined` underlines open as they start. */
private[markdown] class MarkdownRuns(points: Double, breaks: Boolean, mentions: Set[String], pressable: Boolean,
                                      look: RunsLook, code: String, underlined: Int = 0) {
  private var lines: List[MdPart] = Nil
  private var line: List[TextRun] = Nil
  // how many underlines are open (a `<u>` whose `</u>` has not come yet): the words in them underlined
  private var under = underlined

  // `style`, underlined while an underline is open
  private def underOf(style: TextRun): TextRun = if (under > 0 && !style.underline) style.copy(underline = true) else style

  private def lineEnd(): Unit = {
    lines = MdPart(line.reverse, None) :: lines
    line = Nil
  }

  def done(): List[MdPart] = {
    lineEnd()
    // a picture's empty lines either side of it go
    lines.reverse.filter(p => p.image.nonEmpty || p.runs.exists(_.text.trim.nonEmpty))
  }

  def add(content: List[MdInline], style: TextRun): Unit =
    if (mentions.isEmpty && look.emoji.isEmpty) content.foreach(one(_, style)) else {
    var rest = content
    while (rest.nonEmpty) {
      // words that run on from one piece to the next taken together, so a mention or an emoji's name split between
      // them (`:party_parrot:`, cut at its underscore) is still one
      var words = ""
      var more = true
      while (more && rest.nonEmpty) rest.head match {
        case MdInline.Text(t) =>
          words = words + t
          rest = rest.tail
        case _ => more = false
      }
      if (words.nonEmpty) text(words, underOf(style))
      if (rest.nonEmpty) {
        one(rest.head, style)
        rest = rest.tail
      }
    }
  }

  // words, a mention in them drawn as one (not in a link, which is drawn as a link), and the app's own emoji named in
  // them as their pictures
  private def text(words: String, style: TextRun): Unit =
    if (mentions.isEmpty || style.href.nonEmpty) pictured(words, style)
    else Mentions.split(words, mentions).foreach { case (part, named) =>
      if (named) line = style.copy(text = part, color = look.mention,
        background = look.wash,
        href = if (pressable) Mentions.nameOf(part, mentions).map(Mentions.href).getOrElse("") else "") :: line
      else pictured(part, style)
    }

  // words with each of the app's own emoji they name (`CustomEmoji`) as its picture, its name its words
  private def pictured(words: String, style: TextRun): Unit =
    if (look.emoji.isEmpty || words.indexOf(':') < 0) line = style.copy(text = words) :: line
    else CustomEmoji.split(words).foreach { case (part, emoji) =>
      line = emoji.map(e => style.copy(text = part, image = e.source)).getOrElse(style.copy(text = part)) :: line
    }

  private def one(inline: MdInline, given: TextRun): Unit = oneStyled(inline, underOf(given))

  private def oneStyled(inline: MdInline, style: TextRun): Unit = inline match {
    case MdInline.Text(t) => text(t, style)
    case MdInline.SoftBreak => if (breaks) lineEnd() else line = style.copy(text = " ") :: line
    case MdInline.HardBreak => lineEnd()
    // an underline's tags underline what is between them, and only theirs: any other tag is the words it is
    case MdInline.Tag(source) if source == "<u>" => under += 1
    case MdInline.Tag(source) if source == "</u>" && under > 0 => under -= 1
    case MdInline.Tag(source) => text(source, style)
    case MdInline.Emphasis(inside) => add(inside, style.copy(italic = true))
    case MdInline.Strong(inside) => add(inside, style.copy(weight = 700))
    case MdInline.Strike(inside) => add(inside, style.copy(strike = true))
    // (in the app's colour for code where it gives one, but a link's colour inside a link)
    case MdInline.CodeSpan(words) => line = style.copy(text = words, family = look.mono, size = points * 0.88,
      background = look.code, color = if (code.isEmpty || style.href.nonEmpty) style.color else code) :: line
    case MdInline.Hyperlink(href, title, inside) =>
      add(inside, style.copy(href = href, title = title, color = look.link, underline = true))
    case i: MdInline.Picture =>
      lineEnd()
      lines = MdPart(Nil, Some(i)) :: lines
    case MdInline.Pending(source) => line = style.copy(text = source) :: line
  }
}
