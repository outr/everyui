package everyui.monaco

import everyui.render.Platform
import fabric.*

import scala.concurrent.Future

/** Edits across files (a rename's, a code action's), applied as an IDE applies them: each file open in an editor in
  * its own model, as one step that can be undone there; each file not open by the app's file editor
  * (`registerFileEditor`), which writes it to disk, say. A file takes all of its edits or none.
  *
  * {{{
  *   MonacoWorkspace.registerFileEditor((uri, edits) => Future(files.edit(uri, edits)))
  *   MonacoWorkspace.applyWorkspaceEdit(edit).foreach(r => if (!r.applied) warn("Not changed: " + r.failed.mkString(", ")))
  * }}}
  *
  * Renames (MonacoRenameProvider) and code actions (MonacoCodeAction.edit) are applied this way by themselves. */
object MonacoWorkspace {
  private var fileEditor: Option[(String, List[MonacoTextEdit]) => Future[Boolean]] = None

  /** Edits to a file no editor has open: `editor` is given its uri and its edits, and says whether it made them, all of
    * them or none. One file editor: a second replaces the first. Without one, such a file fails. */
  def registerFileEditor(editor: (String, List[MonacoTextEdit]) => Future[Boolean]): Future[MonacoDisposable] = {
    fileEditor = Some(editor)
    Future.successful(new MonacoDisposable(() => {
      if (fileEditor.exists(_ eq editor)) fileEditor = None
      Future.unit
    }))
  }

  /** `edit` applied, file by file in turn: which files changed and which failed, each failed one left as it was. */
  def applyWorkspaceEdit(edit: MonacoWorkspaceEdit): Future[MonacoWorkspaceEditResult] = applying(edit, None)

  /** `edit` applied, the Monaco that asked for it (a rename's, a code action's) first among those that hold a file. */
  private[monaco] def applying(edit: MonacoWorkspaceEdit, asking: Option[MonacoBridge]): Future[MonacoWorkspaceEditResult] = {
    import Monaco.uiThread
    edit.changes.toList.filter(_._2.nonEmpty).foldLeft(Future.successful(MonacoWorkspaceEditResult())) {
      case (before, (uri, edits)) =>
        before.flatMap { done =>
          file(uri, edits, asking).recover { case t: Throwable =>
            Platform.log("[monaco] editing " + uri + " failed: " + t.getMessage)
            false
          }.map(ok => if (ok) done.copy(changed = done.changed :+ uri) else done.copy(failed = done.failed :+ uri))
        }
    }
  }

  // one file: its shared model (MonacoModels), else a model of the app's in a Monaco (the asking one first), else the
  // app's file editor
  private def file(uri: String, edits: List[MonacoTextEdit], asking: Option[MonacoBridge]): Future[Boolean] = {
    import Monaco.uiThread
    MonacoModels.get(uri) match {
      case Some(model) => model.applyEdits(edits, asking)
      case None =>
        val bridges = asking.filter(_.isReady).toList ++ Monaco.live.filterNot(b => asking.exists(_ eq b))
        def tryIn(left: List[MonacoBridge]): Future[Option[Boolean]] = left match {
          case Nil => Future.successful(None)
          case bridge :: rest =>
            bridge.call("models.applyTextEdits", obj("uri" -> str(uri), "edits" -> MonacoTextEdit.json(edits))).map { j =>
              if (Wire.bool(j, "found")) Some(Wire.bool(j, "applied")) else None
            }.recover { case _: Throwable => None }.flatMap {
              case Some(applied) => Future.successful(Some(applied))
              case None => tryIn(rest)
            }
        }
        tryIn(bridges).flatMap {
          case Some(applied) => Future.successful(applied)
          case None => fileEditor match {
            case Some(editor) => Future.unit.flatMap(_ => editor(uri, edits))
            case None => Future.successful(false)
          }
        }
    }
  }
}
