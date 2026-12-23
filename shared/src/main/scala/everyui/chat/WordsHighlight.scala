package everyui.chat

import everyui.theme.Tone

/** One of a message's highlighted passages (`ChatEntry.Message.highlights`) as a words piece drawn from nothing is
  * handed it (`WordsCtx.highlights`): where it lies in the words as they are shown (`from`, up to just before `to`, in
  * the text the piece is handed, `WordsCtx.shown`), its tone, and what a screen reader hears of it (`said`).
  * `MessagePieces.marked` draws words with them marked.
  * `index` is its place in the message's highlights, which `MarkedWords.passageAt` and `passageBoxes` answer by; one
  * made without it (-1) goes by where it stands among those given. */
final case class WordsHighlight(from: Int, to: Int, tone: Tone, said: String, index: Int = -1)

object WordsHighlight {
  /** Where each of `highlights` first lies in `text` (as a Markdown view finds it: whatever the spaces between its
    * words, its marks passed over), in order; one that is not there is passed over. */
  def in(text: String, highlights: Vector[MessageHighlight]): Vector[WordsHighlight] =
    if (highlights.isEmpty || text.isEmpty) Vector.empty
    else highlights.zipWithIndex.flatMap { case (h, i) => everyui.markdown.Passages.at(text, h.text).toVector
      .map { case (from, to) => WordsHighlight(from, to, h.tone, h.said, i) } }.sortBy(_.from)
}
