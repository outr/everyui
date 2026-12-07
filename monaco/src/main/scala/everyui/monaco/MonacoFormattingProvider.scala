package everyui.monaco

import scala.concurrent.Future

/** A formatter for a language: the whole document (`MonacoLanguages.registerDocumentFormattingEditProvider`, Format
  * Document, Ctrl+Alt+L as the app binds it) or a range of it (`registerDocumentRangeFormattingEditProvider`, Format
  * Selection), answered as the edits that format it, which the editor makes as one undo step. */
trait MonacoFormattingProvider {
  def provideFormattingEdits(params: MonacoFormattingParams): Future[List[MonacoTextEdit]]
}

object MonacoFormattingProvider {
  def apply(f: MonacoFormattingParams => Future[List[MonacoTextEdit]]): MonacoFormattingProvider = new MonacoFormattingProvider {
    def provideFormattingEdits(params: MonacoFormattingParams): Future[List[MonacoTextEdit]] = f(params)
  }
}
