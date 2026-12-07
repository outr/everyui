package everyui.monaco

import fabric.*
import fabric.rw.*

/** One suggestion: `label` in the list, `insertText` put in its place (a snippet with
  * `MonacoInsertTextRule.InsertAsSnippet`), `detail` beside it and `documentation` (Markdown) in its details. Monaco's
  * `CompletionItem`.
  *
  * What it replaces: `range`, or `insertRange` and `replaceRange` (Enter inserts over the first, Tab replaces the
  * second, which also takes the rest of the word after the caret). Given none, Enter replaces the word up to the caret
  * and Tab the whole word at it.
  *
  * `labelDetail` shows right after the label (a method's parameters) and `labelDescription` at the right edge (its
  * type). `additionalTextEdits` are made with it as it is accepted, in the same undo step (an import it needs);
  * `command` runs after (`MonacoCommand.triggerParameterHints`). `tags` draws it struck through
  * (`MonacoCompletionItemTag.Deprecated`). `data` is the app's own, given back untouched to the provider's
  * `resolveCompletionItem`. */
case class MonacoCompletionItem(label: String, kind: MonacoCompletionKind, insertText: String, detail: Option[String] = None,
                                documentation: Option[String] = None, sortText: Option[String] = None,
                                filterText: Option[String] = None, insertTextRules: Int = MonacoInsertTextRule.None,
                                range: Option[MonacoRange] = None, preselect: Option[Boolean] = None,
                                commitCharacters: List[String] = Nil, additionalTextEdits: List[MonacoTextEdit] = Nil,
                                data: Option[String] = None, insertRange: Option[MonacoRange] = None,
                                replaceRange: Option[MonacoRange] = None, tags: List[MonacoCompletionItemTag] = Nil,
                                labelDetail: Option[String] = None, labelDescription: Option[String] = None,
                                command: Option[MonacoCommand] = None) {
  def toJson: Json = Wire.obj(
    "label" -> str(label), "kind" -> num(kind.wire), "insertText" -> str(insertText), "insertTextRules" -> num(insertTextRules),
    "detail" -> Wire.opt(detail)(str),
    "documentation" -> Wire.opt(documentation)(d => obj("value" -> str(d), "isTrusted" -> bool(false))),
    "sortText" -> Wire.opt(sortText)(str), "filterText" -> Wire.opt(filterText)(str), "range" -> Wire.opt(range)(_.json),
    "preselect" -> Wire.opt(preselect)(bool),
    "commitCharacters" -> (if (commitCharacters.isEmpty) Null else arr(commitCharacters.map(c => str(c))*)),
    "additionalTextEdits" -> (if (additionalTextEdits.isEmpty) Null else MonacoTextEdit.json(additionalTextEdits)),
    "data" -> Wire.opt(data)(str), "insertRange" -> Wire.opt(insertRange)(_.json),
    "replaceRange" -> Wire.opt(replaceRange)(_.json),
    "tags" -> (if (tags.isEmpty) Null else arr(tags.map(t => num(t.wire))*)),
    "labelDetail" -> Wire.opt(labelDetail)(str), "labelDescription" -> Wire.opt(labelDescription)(str),
    "command" -> Wire.opt(command)(_.toJson))
}

object MonacoCompletionItem {
  /** A suggestion read back as `toJson` wrote it: what the bridge gives back to resolve. */
  def fromJson(json: Json): MonacoCompletionItem = {
    def text(key: String): Option[String] = json.get(key).filter(_.isStr).map(_.asString)
    def range(key: String): Option[MonacoRange] = json.get(key).filter(_.isObj).map(_.as[MonacoRange])
    def list(key: String): List[Json] = json.get(key).filter(_.isArr).map(_.asVector.toList).getOrElse(Nil)
    MonacoCompletionItem(
      label = Wire.string(json, "label"),
      kind = MonacoCompletionKind.values.find(_.wire == Wire.int(json, "kind")).getOrElse(MonacoCompletionKind.Text),
      insertText = Wire.string(json, "insertText"),
      detail = text("detail"),
      documentation = json.get("documentation").flatMap(d => if (d.isStr) Some(d.asString) else d.get("value").filter(_.isStr).map(_.asString)),
      sortText = text("sortText"),
      filterText = text("filterText"),
      insertTextRules = Wire.int(json, "insertTextRules"),
      range = range("range"),
      preselect = json.get("preselect").filter(_.isBool).map(_.asBoolean),
      commitCharacters = list("commitCharacters").filter(_.isStr).map(_.asString),
      additionalTextEdits = MonacoTextEdit.list(json.get("additionalTextEdits")),
      data = text("data"),
      insertRange = range("insertRange"),
      replaceRange = range("replaceRange"),
      tags = list("tags").filter(_.isNum).flatMap(t => MonacoCompletionItemTag.fromWire(t.asInt)),
      labelDetail = text("labelDetail"),
      labelDescription = text("labelDescription"),
      command = json.get("command").filter(_.isObj).map(MonacoCommand.fromJson))
  }
}
