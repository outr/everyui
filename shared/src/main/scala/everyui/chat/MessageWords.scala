package everyui.chat

import everyui.component.{Component, Container}
import everyui.markdown.MarkdownView
import reactify.*

/** A message's words as a transcript's `render` makes them, saying which Markdown in them takes what the transcript
  * wires into a message's words: its `mentions` and `onMention`, and the message's highlights
  * (`ChatEntry.Message.highlights`). A render of the app's own that draws Markdown its own way (a file-link overlay over
  * a `MessageMarkdown`, a `MarkdownView` of its own style) keeps both, by mixing this in where the Markdown is not among
  * what it holds when made, or by holding it there. Words that are not Markdown (`MessageText.plain`) have neither. */
trait MessageWords {
  /** The Markdown the message's words are drawn in, where they are: what mentions and highlights are marked in. Its
    * `passages` are the message's highlights, in order: which is under a point is `MarkdownView.passageAt(x, y)`, and
    * where one is drawn `MarkdownView.passageBoxes`. */
  def markdown: Option[MarkdownView]

  /** How wide the words' last line is drawn, from their start edge in the page's direction, where that is known: what
    * a grouped message's time at the bubble's foot (`Transcript.footTimes`) sits in the room of, after it. None (the
    * default) where it is not, the time then beside the words where the bubble can widen for it, else under them. */
  def lastLine: Val[Option[Double]] = MessageWords.unknown
}

object MessageWords {
  private val unknown: Val[Option[Double]] = Var[Option[Double]](None)

  /** How wide the last line of `words` is (`lastLine`), where they say: none for words that are not `MessageWords`. */
  def lastLineOf(words: Component): Option[Val[Option[Double]]] = words match {
    case w: MessageWords => Some(w.lastLine)
    case _ => None
  }

  /** The Markdown in `words`, a message's words as a render made them: where it says (`MessageWords`), else `words`
    * itself where it is one, else the first among what it holds (in the order they are drawn, depth first). None for
    * words that hold no Markdown. */
  def markdownOf(words: Component): Option[MarkdownView] = words match {
    case w: MessageWords => w.markdown
    case v: MarkdownView => Some(v)
    case c: Container => first(c.children().toList)
    case _ => None
  }

  private def first(list: List[Component]): Option[MarkdownView] = list match {
    case Nil => None
    case head :: rest => markdownOf(head).orElse(first(rest))
  }
}
