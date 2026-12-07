package everyui.monaco

import scala.concurrent.Future

/** Quick fixes and refactorings for a language (`MonacoLanguages.registerCodeActionProvider`): asked as the cursor
  * comes to rest (for the lightbulb) and as the user asks (Alt+Enter, Ctrl+., a tap on the lightbulb).
  * `providedCodeActionKinds` names the kinds it gives (MonacoCodeActionKind), so it is not asked for others; none, any.
  *
  * `resolveCodeAction`, where given, fills in the edit of an action given without one, once it is chosen: a language
  * server's `codeAction/resolve`. */
trait MonacoCodeActionProvider {
  def providedCodeActionKinds: List[String] = Nil
  def provideCodeActions(params: MonacoCodeActionParams): Future[List[MonacoCodeAction]]
  def resolveCodeAction: Option[(MonacoCodeAction, MonacoCancellationToken) => Future[MonacoCodeAction]] = None
}

object MonacoCodeActionProvider {
  /** A provider from a function, of `kinds`. */
  def apply(kinds: String*)(f: MonacoCodeActionParams => Future[List[MonacoCodeAction]]): MonacoCodeActionProvider =
    new MonacoCodeActionProvider {
      override def providedCodeActionKinds: List[String] = kinds.toList
      def provideCodeActions(params: MonacoCodeActionParams): Future[List[MonacoCodeAction]] = f(params)
    }

  /** A provider from two functions: the actions, and an action's edit filled in once it is chosen. */
  def resolving(kinds: String*)(f: MonacoCodeActionParams => Future[List[MonacoCodeAction]])
               (resolve: (MonacoCodeAction, MonacoCancellationToken) => Future[MonacoCodeAction]): MonacoCodeActionProvider =
    new MonacoCodeActionProvider {
      override def providedCodeActionKinds: List[String] = kinds.toList
      def provideCodeActions(params: MonacoCodeActionParams): Future[List[MonacoCodeAction]] = f(params)
      override def resolveCodeAction: Option[(MonacoCodeAction, MonacoCancellationToken) => Future[MonacoCodeAction]] =
        Some(resolve)
    }
}
