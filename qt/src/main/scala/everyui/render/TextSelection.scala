package everyui.render

import everyui.markdown.{MarkdownHtml, MarkdownPlain, MdBlock, MdInline, MdItem}
import everyui.qt.{Host, Ids}

/** Words selected with the pointer, Qt edition: the layer selects them (a drag across words that can be selected, a
  * double click's word, a third click's node, Shift and a click carrying it on: everyui_qt.cpp) and lights them; here
  * they are read and copied, as the web's page copies its selection.
  *
  * Ctrl+C (or Ctrl+Insert, or a keyboard's Copy key) that nothing in the app took copies them. Where they lie in views
  * that say what they are when copied (`Component.copyAs`), the copy is clean HTML and plain prose, as `RichCopy` makes
  * it on the web: the outline of the selection the layer gives (`SelectedPart`) read into Markdown's blocks — a
  * paragraph, a heading, a list and its items, code, a quote, a rule, a table's rows and cells, from the views' tags, and
  * the bold, slant, strikethrough, code and links of their words from their runs — and written as `MarkdownHtml` and
  * `MarkdownPlain` write them. A selection inside one paragraph, heading or cell copies as those words alone; one inside
  * a code block as code; one across a list's items, a table's rows or a quote's blocks within them. Words in nothing
  * tagged go as a paragraph of their own; what is tagged "none" is left out. Elsewhere the copy is the words. */
object TextSelection {
  /** The layer's word that a press went down on words that can be selected, told to `Pointer.pressedText` (a list's row
    * is not dragged from there): heard once the first view says its words can be selected. */
  lazy val heard: Unit = Host.onWindow(Ids.WordsPressed, (_, _, _) => everyui.event.Pointer.pressedText())

  /** The words selected, each node's a line apart; "" for none. */
  def text(): String = Host.getStr(0L, Ids.WordsText)

  /** `name`, pressed now with the modifiers held, copying the words selected where there are any: Ctrl+C, Ctrl+Insert
    * or the Copy key. Whether it copied them. */
  def copyKey(name: String): Boolean = {
    val held = Host.modifierBits & 15
    val copies = name == "Copy" || (held == 1 && (name.toLowerCase == "c" || name == "Insert"))
    copies && Platform.selectsText() && Platform.clipboard() && {
      val words = text()
      words.nonEmpty && {
        selection() match {
          case Some((html, plain)) => Platform.copyRich(html, plain)
          case None => Platform.copyText(words)
        }
        true
      }
    }
  }

  /** The selection as HTML and as text, where it touches views that say how they copy; else None. */
  def selection(): Option[(String, String)] = SelectedPart.parse(Host.getStr(0L, Ids.WordsCopy)).flatMap { top =>
    // the innermost node that holds all of it, and the nodes over it, nearest first
    var common = top
    var over: List[SelectedPart] = Nil
    def inner(p: SelectedPart): List[SelectedPart] = p.parts.filter(c => !c.piece && c.taken)
    while (!common.parts.exists(_.piece) && inner(common).size == 1) {
      over = common :: over
      common = inner(common).head
    }
    val path = common :: over
    if (!tagged(common, path)) None
    else {
      val found = blocks(common, path)
      if (found.isEmpty) None else Some((MarkdownHtml.blocks(found), MarkdownPlain.blocks(found)))
    }
  }

  // the nearest at or over the common node (`path`, nearest first) that says how it copies, unless it is left out
  private def marked(path: List[SelectedPart]): Option[(SelectedPart, List[SelectedPart])] =
    path.indices.find(i => path(i).tag.nonEmpty).map(i => (path(i), path.drop(i))).filter(_._1.tag != "none")

  // whether the selection is in, or runs across, something that says how it copies
  private def tagged(common: SelectedPart, path: List[SelectedPart]): Boolean = {
    def inside(p: SelectedPart): Boolean = p.parts.exists(c => !c.piece && c.taken && (c.tag.nonEmpty || inside(c)))
    marked(path).nonEmpty || inside(common)
  }

  // the blocks of the selection, from where it lies: in one paragraph, heading or cell its words alone; in a code block
  // code; in a list, a quote or a table within it
  private def blocks(common: SelectedPart, path: List[SelectedPart]): List[MdBlock] = marked(path) match {
    case Some((m, from)) =>
      val t = m.tag
      if (t == "p" || t == "td" || t == "th" || heading(t)) paragraph(words(m, t))
      else if (t == "li") flow(m)
      else if (t == "tr") from.find(_.tag == "table").map(block).getOrElse(Nil)
      else block(m)
    case None => block(common)
  }

  // what `p` holds of the selection
  private def block(p: SelectedPart): List[MdBlock] =
    if (p.piece) paragraph(List(MdInline.Text(p.words)))
    else if (!taken(p)) Nil
    else {
      val t = p.tag
      if (t == "p") paragraph(words(p, t))
      else if (heading(t)) {
        val content = words(p, t)
        if (content.isEmpty) Nil else List(MdBlock.Heading(t.charAt(1) - '0', content))
      }
      else if (t == "pre") {
        val code = text(p)
        if (code.isEmpty) Nil else List(MdBlock.CodeBlock("", code))
      }
      else if (t == "blockquote") {
        val inside = flow(p)
        if (inside.isEmpty) Nil else List(MdBlock.Quote(inside))
      }
      else if (t == "ul" || t.startsWith("ol")) list(p, t)
      else if (t == "hr") List(MdBlock.Rule)
      else if (t == "table") table(p)
      else if (t == "li") flow(p)
      else if (t == "tr" || t == "td" || t == "th") paragraph(words(p, t))
      else if (says(p)) flow(p)
      else paragraph(words(p, ""))
    }

  // whether anything under `p` says how it copies
  private def says(p: SelectedPart): Boolean = p.parts.exists(c => !c.piece && (c.tag.nonEmpty || says(c)))

  private def taken(p: SelectedPart): Boolean = p.taken && p.tag != "none"

  private def flow(p: SelectedPart): List[MdBlock] = p.parts.flatMap(block)

  private def paragraph(content: List[MdInline]): List[MdBlock] =
    if (MdInline.plain(content).trim.isEmpty) Nil else List(MdBlock.Paragraph(content))

  // a list's items the selection reaches, numbered from the first of them
  private def list(p: SelectedPart, t: String): List[MdBlock] = {
    val all = under(p, "li")
    val items = all.filter(taken)
    val first = all.indexWhere(taken)
    val start = (if (t.length > 3) t.substring(3).trim.toIntOption.getOrElse(1) else 1) + math.max(0, first)
    val made = items.map(li => MdItem(flow(li))).filter(_.blocks.nonEmpty)
    if (made.isEmpty) Nil else List(MdBlock.BulletList(t.startsWith("ol"), start, tight = true, made))
  }

  // a table's rows the selection reaches, its header first where it is one of them
  private def table(p: SelectedPart): List[MdBlock] = {
    val rows = under(p, "tr").filter(taken).map { r =>
      val cells = under(r, "td", "th").filter(taken)
      (cells.forall(_.tag == "th"), cells.map(c => words(c, c.tag)))
    }.filter(_._2.nonEmpty)
    if (rows.isEmpty) Nil
    else if (rows.head._1) List(MdBlock.TableBlock(Nil, rows.head._2, rows.tail.map(_._2)))
    else List(MdBlock.TableBlock(Nil, Nil, rows.map(_._2)))
  }

  // the nodes tagged `t` (or `or`) under `p`, not looking inside them
  private def under(p: SelectedPart, t: String, or: String = ""): List[SelectedPart] = p.parts.flatMap { c =>
    if (c.piece) Nil
    else if (c.tag == t || (or.nonEmpty && c.tag == or)) List(c)
    else if (c.tag == "none") Nil
    else under(c, t, or)
  }

  private def heading(t: String): Boolean = t.length == 2 && t.charAt(0) == 'h' && t.charAt(1).isDigit

  // the code's selected text, its nodes' lines apart
  private def text(p: SelectedPart): String = {
    val out = new StringBuilder
    def walk(at: SelectedPart): Unit =
      if (at.piece) out.append(at.words)
      else if (taken(at)) {
        if (out.nonEmpty && out.last != '\n') out.append('\n')
        at.parts.foreach(walk)
      }
    p.parts.foreach(walk)
    MarkdownPlain.trimEnd(out.toString)
  }

  // the words of a paragraph, a heading or a cell (`t`) the selection holds, with their marks: its nodes' words a line
  // apart, or a space where it is no block of words (`t` empty)
  private def words(p: SelectedPart, t: String): List[MdInline] = {
    // the marks a heading's or a header's own weight would give every word
    val bold = !(heading(t) || t == "th")
    var pieces: List[(String, String, String)] = Nil
    def walk(at: SelectedPart): Unit =
      if (at.piece) {
        if (at.words.nonEmpty) pieces = (at.words, if (bold) at.marks else at.marks.replace("b", ""), at.href) :: pieces
      }
      else if (taken(at)) {
        if (pieces.nonEmpty && pieces.head._2 != "\n") pieces = ("", "\n", "") :: pieces
        at.parts.foreach(walk)
      }
    p.parts.foreach(walk)
    // the line breaks at either end gone, and words beside each other with the same marks made one
    var ordered: List[(String, String, String)] = Nil
    pieces.dropWhile(_._2 == "\n").reverse.dropWhile(_._2 == "\n").foreach { piece =>
      if (ordered.nonEmpty && piece._2 != "\n" && ordered.head._2 == piece._2 && ordered.head._3 == piece._3)
        ordered = (ordered.head._1 + piece._1, piece._2, piece._3) :: ordered.tail
      else ordered = piece :: ordered
    }
    ordered = ordered.reverse
    var out: List[MdInline] = Nil
    var linked: List[MdInline] = Nil
    var linking = ""
    def endLink(): Unit = {
      if (linked.nonEmpty) out = MdInline.Hyperlink(linking, "", linked.reverse) :: out
      linked = Nil
    }
    ordered.foreach { piece =>
      if (piece._2 == "\n") {
        endLink()
        out = (if (t.isEmpty) MdInline.Text(" ") else MdInline.HardBreak) :: out
      }
      else {
        val styled = style(piece._1, piece._2)
        if (piece._3 != linking) endLink()
        linking = piece._3
        if (piece._3.isEmpty) out = styled :: out else linked = styled :: linked
      }
    }
    endLink()
    out.reverse
  }

  // `s` with what its marks say: code, struck, slanted, bold
  private def style(s: String, marks: String): MdInline = {
    val base: MdInline = if (marks.contains("c")) MdInline.CodeSpan(s) else MdInline.Text(s)
    val struck = if (marks.contains("s")) MdInline.Strike(List(base)) else base
    val slanted = if (marks.contains("i")) MdInline.Emphasis(List(struck)) else struck
    if (marks.contains("b")) MdInline.Strong(List(slanted)) else slanted
  }
}
