package everyui.monaco

import fabric.*

/** A quick fix or a refactoring offered at a place: its `title` in the menu, its `kind` (MonacoCodeActionKind), whether
  * it is the preferred fix (`isPreferred`: what Alt+Enter's autofix applies), the `diagnostics` (markers) it fixes, and
  * what choosing it does: its `edit` applied across the files it names (MonacoWorkspace), then its `command` run.
  * `disabled` shows it greyed with the reason. An action given without its edit has it filled in by the provider's
  * `resolveCodeAction` once chosen; `data` is the app's own, given back untouched. Monaco's `CodeAction`. */
case class MonacoCodeAction(title: String, kind: Option[String] = None, isPreferred: Boolean = false,
                            edit: Option[MonacoWorkspaceEdit] = None, command: Option[MonacoCommand] = None,
                            diagnostics: List[MonacoMarker] = Nil, disabled: Option[String] = None,
                            data: Option[String] = None) {
  def toJson: Json = Wire.obj("title" -> str(title), "kind" -> Wire.opt(kind)(str),
    "isPreferred" -> (if (isPreferred) bool(true) else Null), "edit" -> Wire.opt(edit)(_.toJson),
    "command" -> Wire.opt(command)(_.toJson),
    "diagnostics" -> (if (diagnostics.isEmpty) Null else arr(diagnostics.map(_.toJson)*)),
    "disabled" -> Wire.opt(disabled)(str), "data" -> Wire.opt(data)(str))
}

object MonacoCodeAction {
  /** An action read back as `toJson` wrote it: what the bridge gives back once it is chosen. */
  def fromJson(json: Json): MonacoCodeAction = {
    def text(key: String): Option[String] = json.get(key).filter(_.isStr).map(_.asString)
    MonacoCodeAction(Wire.string(json, "title"), text("kind"), Wire.bool(json, "isPreferred"),
      json.get("edit").filter(_.isObj).map(MonacoWorkspaceEdit.fromJson),
      json.get("command").filter(_.isObj).map(MonacoCommand.fromJson),
      json.get("diagnostics").filter(_.isArr).map(_.asVector.toList.map(MonacoMarker.fromJson)).getOrElse(Nil),
      text("disabled"), text("data"))
  }
}
