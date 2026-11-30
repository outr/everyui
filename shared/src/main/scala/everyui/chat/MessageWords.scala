package everyui.chat

import everyui.component.{Component, Container}
import everyui.markdown.MarkdownView

/** A message's words as a transcript's `render` makes them, saying which Markdown in them takes what the transcript
  * wires into a message's words: its `mentions` and `onMention`, and the message's highlights
  * (`ChatEntry.Message.highlights`). A render of the app's own that draws Markdown its own way (a file-link overlay over
  * a `MessageMarkdown`, a `MarkdownView` of its own style) keeps both, by mixing this in where the Markdown is not among
  * what it holds when made, or by holding it there. Words that are not Markdown (`MessageText.plain`) have neither. */
trait MessageWords {
  /** The Markdown the message's words are drawn in, where they are: what mentions and highlights are marked in. */
  def markdown: Option[MarkdownView]
}

object MessageWords {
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
