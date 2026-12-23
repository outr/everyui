package everyui.chat

import everyui.component.Component
import reactify.*

/** What a message's words piece (`MessageParts.words`) is handed: the message (`piece`), its words as they are to be
  * drawn (`shown`: while they stream in, taken up once a frame, "…" until the first arrive; never `m.text` itself), the
  * widest they may be (`across`), the transcript's way of drawing words (`render`: its `Transcript.render`, Markdown by
  * default, with its mentions; `MessagePieces.words` draws with it), and the message's highlighted passages where they
  * lie in `shown` (`highlights`, made the first time a piece asks).
  *
  * Words drawn by `render` (EveryUI's piece, or a piece wrapping it) have the highlights marked as before, wherever
  * the Markdown is (`MessageWords`); words drawn from nothing mark them themselves from `highlights`
  * (`MessagePieces.marked`), or have none marked. Whatever a piece gives can be selected and copied
  * (`Component.selectable` is set on it), and is copied as the transcript's `copyText` says. */
final class WordsCtx(val piece: PieceCtx, val shown: Val[String], val across: Val[Double],
                     val render: (Val[String], Val[Double]) => Component,
                     highlightsOf: => Val[Vector[WordsHighlight]]) {
  /** The message's highlighted passages where they lie in `shown`, as they change: none until the transcript marks them
    * (its "highlights" decorator), and none for a message with none. */
  lazy val highlights: Val[Vector[WordsHighlight]] = highlightsOf
}
