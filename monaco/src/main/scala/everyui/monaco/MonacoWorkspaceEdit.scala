package everyui.monaco

import fabric.*

/** Edits to several documents at once, by uri: a rename's, a code action's. Each document's ranges are as it was before
  * any of its edits. Applied with `MonacoWorkspace.applyWorkspaceEdit`. */
case class MonacoWorkspaceEdit(changes: Map[String, List[MonacoTextEdit]]) {
  def isEmpty: Boolean = changes.values.forall(_.isEmpty)

  def toJson: Json = obj(changes.toList.map { case (uri, edits) => uri -> MonacoTextEdit.json(edits) }*)
}

object MonacoWorkspaceEdit {
  def of(changes: (String, List[MonacoTextEdit])*): MonacoWorkspaceEdit = MonacoWorkspaceEdit(changes.toMap)

  def fromJson(json: Json): MonacoWorkspaceEdit =
    MonacoWorkspaceEdit(if (json.isObj) json.asMap.toList.map { case (uri, edits) => uri -> MonacoTextEdit.list(Some(edits)) }.toMap
      else Map.empty)
}
