package everyui.monaco

import scala.concurrent.Future

/** Suggestions for a language (`MonacoLanguages.registerCompletionProvider`), asked for as the user types one of
  * `triggerCharacters`, or asks (Ctrl+Space).
  *
  * `resolveCompletionItem`, where given, fills in a suggestion as the selection lands on it (its documentation, its
  * detail, the edits it brings), as a language server gives them only then: handed the suggestion as it was given
  * (its `data` untouched), it answers it filled in. Without it, suggestions show as given. */
trait MonacoCompletionProvider {
  def triggerCharacters: List[String] = Nil
  def provideCompletionItems(params: MonacoCompletionParams): Future[MonacoCompletionList]
  def resolveCompletionItem: Option[(MonacoCompletionItem, MonacoCancellationToken) => Future[MonacoCompletionItem]] = None
}

object MonacoCompletionProvider {
  /** A provider from a function. */
  def apply(triggers: String*)(f: MonacoCompletionParams => Future[MonacoCompletionList]): MonacoCompletionProvider =
    new MonacoCompletionProvider {
      override def triggerCharacters: List[String] = triggers.toList
      def provideCompletionItems(params: MonacoCompletionParams): Future[MonacoCompletionList] = f(params)
    }

  /** A provider from two functions: the suggestions, and each filled in as the selection lands on it. */
  def resolving(triggers: String*)(f: MonacoCompletionParams => Future[MonacoCompletionList])
               (resolve: (MonacoCompletionItem, MonacoCancellationToken) => Future[MonacoCompletionItem]): MonacoCompletionProvider =
    new MonacoCompletionProvider {
      override def triggerCharacters: List[String] = triggers.toList
      def provideCompletionItems(params: MonacoCompletionParams): Future[MonacoCompletionList] = f(params)
      override def resolveCompletionItem: Option[(MonacoCompletionItem, MonacoCancellationToken) => Future[MonacoCompletionItem]] =
        Some(resolve)
    }
}
