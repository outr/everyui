package everyui.chat

import everyui.component.{Container, RichText}
import everyui.component.types.{TextDirection, WhiteSpace}
import everyui.markdown.{Passage, PassageBox, PassageBoxes}
import everyui.text.TextRun
import everyui.theme.Theme
import reactify.*

/** A message's words drawn plain with its highlighted passages marked (`MessagePieces.marked`): each on a wash of its
  * tone with a line of it under (`Passage.wash`, `Passage.line`), as Markdown words mark them. As wide as its longest
  * line (measured on one line first, out of sight), wrapped at `widest`, its line breaks kept, a word too long for a
  * line broken where it must be. */
class MarkedWords(text: Val[String], highlights: Val[Vector[WordsHighlight]], widest: Val[Double],
                  points: Double = Theme.typeScale().size(Theme.typeScale().body, 14.0)) extends Container {
  private def runs(): List[TextRun] = MarkedWords.runs(text(), highlights())
  private val natural: RichText = new RichText {
    whiteSpace @= WhiteSpace.Pre
    font.size @= points
    visible @= false
  }
  natural.runs := List(TextRun(text()))
  /** The words as drawn. */
  val words: RichText = new RichText {
    whiteSpace @= WhiteSpace.PreWrap
    font.size @= points
    color := Theme.text()
  }
  words.direction @= TextDirection.Auto
  words.wrapAnywhere @= true
  words.runs := runs()
  words.size.width := math.max(1.0,
    if (!natural.measured.known()) widest() else math.min(widest(), math.ceil(natural.size.width()) + 1.0))
  size.width := words.size.width()
  size.height := words.size.height()
  children ++= List(natural, words)

  /** Which of the highlights is under `x`, `y` in its own box, by its place in the message's highlights
    * (`WordsHighlight.index`), as `MarkdownView.passageAt` answers for Markdown words: where two overlap, the one whose
    * wash is drawn there. */
  def passageAt(x: Double, y: Double): Option[Int] = {
    val all = highlights.get
    if (all.isEmpty || !PassageBoxes.near(this, words, x, y)) None
    else MarkedWords.placed(all).sortBy(_._2.from)
      .find(h => PassageBoxes.under(this, words, h._2.from, h._2.to, x, y)).map(_._1)
  }

  /** Where the highlight at `index` of the message's is drawn, in its own coordinates, a box for each line it takes, as
    * `MarkdownView.passageBoxes` answers for Markdown words. */
  def passageBoxes(index: Int): Vector[PassageBox] = MarkedWords.placed(highlights.get).filter(_._1 == index)
    .flatMap(h => PassageBoxes.of(this, words, h._2.from, h._2.to))

  override def kind: String = "MarkedWords"
}

object MarkedWords {
  // each highlight with its place in the message's: its own, or where it stands among those given
  private def placed(all: Vector[WordsHighlight]): Vector[(Int, WordsHighlight)] =
    all.zipWithIndex.map { case (h, i) => (if (h.index >= 0) h.index else i, h) }
  // a colour as a run takes it
  private def hex(c: everyui.Color): String = if (c.alpha >= 1.0) c.toHex else c.toHexAlpha

  /** `text` as runs, cut where each of `highlights` starts and ends, those within one marked in its tone. */
  def runs(text: String, highlights: Vector[WordsHighlight]): List[TextRun] =
    if (highlights.isEmpty) List(TextRun(text))
    else {
      var out: List[TextRun] = Nil
      var at = 0
      highlights.sortBy(_.from).foreach { h =>
        val from = math.max(at, math.min(text.length, h.from))
        val to = math.max(from, math.min(text.length, h.to))
        if (from > at) out = TextRun(text.substring(at, from)) :: out
        if (to > from) out = TextRun(text.substring(from, to), mark = hex(Passage.wash(h.tone)),
          markLine = hex(Passage.line(h.tone))) :: out
        at = math.max(at, to)
      }
      if (at < text.length) out = TextRun(text.substring(at)) :: out
      out.reverse
    }
}
