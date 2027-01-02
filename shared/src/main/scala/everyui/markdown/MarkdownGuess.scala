package everyui.markdown

/** About how tall a block of Markdown draws, `width` wide, before it is made (`MarkdownBuild`): from the length of its
  * lines, near enough that the room kept for it is about what it takes. */
private[markdown] object MarkdownGuess {
  /** `block`'s height in `style`, 0 for one that shows nothing; `breaks` where a line break of the text is one. */
  def height(block: MdBlock, style: MarkdownStyle, width: Double, breaks: Boolean): Double = block match {
    case p: MdBlock.Paragraph => words(p.pieces.toList, style.points, style, width, breaks)
    case MdBlock.Heading(level, content) => words(content, style.heading(level), style, width, breaks)
    case MdBlock.CodeBlock(_, code, _) => lines(code) * style.codePoints * 1.4 + 46.0
    case MdBlock.Quote(inside) => math.max(30.0, column(inside, style, width - 17.0, breaks, style.spacing))
    case MdBlock.BulletList(_, _, tight, items) =>
      val gap = style.spacing * (if (tight) 0.3 else 0.7)
      val within = if (tight) style.spacing * 0.3 else style.spacing
      var tall = 0.0
      items.foreach(i => tall += gap + column(i.blocks, style, width - style.indent, breaks, within))
      math.max(0.0, tall - gap)
    case MdBlock.TableBlock(_, _, rows) => (rows.size + 1) * style.points * 2.3
    case MdBlock.Rule => 1.0
    case MdBlock.Html(source) => lines(source) * style.points * lineHeight
    case MdBlock.Definitions(_) => 0.0
  }

  /** Whether `block` surely takes all of `width`: one that always does, or holding a line that could not be drawn
    * narrower however thin its letters are. */
  def fills(block: MdBlock, style: MarkdownStyle, width: Double, breaks: Boolean): Boolean = block match {
    case p: MdBlock.Paragraph => long(p.pieces.toList, style.points, width, breaks)
    case MdBlock.Heading(level, content) => long(content, style.heading(level), width, breaks)
    case MdBlock.Quote(inside) => inside.exists(b => fills(b, style, width, breaks))
    case MdBlock.BulletList(_, _, _, items) => items.exists(_.blocks.exists(b => fills(b, style, width, breaks)))
    case MdBlock.Html(_) => false
    case MdBlock.Definitions(_) => false
    case _ => true
  }

  // a line's height, and a letter's width, as multiples of the words' size
  private val lineHeight: Double = 1.43
  private val letter: Double = 0.5
  private val thinLetter: Double = 0.3

  private def column(blocks: List[MdBlock], style: MarkdownStyle, width: Double, breaks: Boolean, gap: Double): Double = {
    var tall = 0.0
    blocks.foreach { b =>
      val h = height(b, style, width, breaks)
      if (h > 0.0) tall += h + gap
    }
    math.max(0.0, tall - gap)
  }

  private def words(content: List[MdInline], points: Double, style: MarkdownStyle, width: Double,
                    breaks: Boolean): Double = {
    val across = math.max(8.0, width / (points * letter))
    var rows = 0.0
    var tall = 0.0
    lengths(content, breaks).foreach(n => rows += math.max(1.0, math.ceil(n.toDouble / across)))
    content.foreach {
      case MdInline.Picture(_, _, _) => tall += math.min(220.0, style.imageHeight)
      case _ => ()
    }
    tall + rows * points * lineHeight
  }

  private def long(content: List[MdInline], points: Double, width: Double, breaks: Boolean): Boolean =
    lengths(content, breaks).exists(n => n.toDouble * points * thinLetter >= width) || content.exists {
      case MdInline.Picture(_, _, _) => true
      case _ => false
    }

  // how many letters each line of `content` has, as it is drawn with room for all of it
  private def lengths(content: List[MdInline], breaks: Boolean): List[Int] = {
    var out: List[Int] = Nil
    var n = 0
    content.foreach { i =>
      val ends = i match {
        case MdInline.HardBreak => true
        case MdInline.SoftBreak => breaks
        case _ => false
      }
      if (ends) {
        out = n :: out
        n = 0
      }
      else n += MdInline.plain(i :: Nil).length
    }
    n :: out
  }

  private def lines(text: String): Double = {
    var n = 1
    var at = text.indexOf("\n")
    while (at >= 0) {
      n += 1
      at = text.indexOf("\n", at + 1)
    }
    n.toDouble
  }
}
