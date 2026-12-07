package everyui.monaco

import scala.concurrent.Future

/** Rename symbol for a language (`MonacoLanguages.registerRenameProvider`, F2 or Shift+F6 in the editor):
  * `provideRenameEdits` answers the edits of every file the rename touches, which EveryUI applies
  * (MonacoWorkspace.applyWorkspaceEdit: open files in their own models, one undo step each; the rest through the app's
  * file editor); none, nothing to rename.
  *
  * `prepareRename`, where given, is asked first, as the rename box opens: the symbol's range and the text to start
  * from (`Right`), or why it cannot be renamed (`Left`), which Monaco shows at the cursor. Without it, the word at the
  * cursor is renamed. */
trait MonacoRenameProvider {
  def provideRenameEdits(params: MonacoRenameParams): Future[Option[MonacoWorkspaceEdit]]
  def prepareRename: Option[MonacoProviderParams => Future[Either[String, MonacoRenameLocation]]] = None
}

object MonacoRenameProvider {
  def apply(f: MonacoRenameParams => Future[Option[MonacoWorkspaceEdit]]): MonacoRenameProvider = new MonacoRenameProvider {
    def provideRenameEdits(params: MonacoRenameParams): Future[Option[MonacoWorkspaceEdit]] = f(params)
  }

  /** A provider that prepares the rename first (`prepare`), then renames (`f`). */
  def preparing(prepare: MonacoProviderParams => Future[Either[String, MonacoRenameLocation]])
               (f: MonacoRenameParams => Future[Option[MonacoWorkspaceEdit]]): MonacoRenameProvider = new MonacoRenameProvider {
    def provideRenameEdits(params: MonacoRenameParams): Future[Option[MonacoWorkspaceEdit]] = f(params)
    override def prepareRename: Option[MonacoProviderParams => Future[Either[String, MonacoRenameLocation]]] = Some(prepare)
  }
}
