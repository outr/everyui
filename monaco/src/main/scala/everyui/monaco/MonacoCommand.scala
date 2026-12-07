package everyui.monaco

import fabric.*

/** A command run with its `arguments`: one of Monaco's own (`editor.action.triggerParameterHints`) or the app's
  * (`MonacoLanguages.registerCommand`). `title` names it where it shows. Monaco's `Command`. */
case class MonacoCommand(id: String, title: String = "", arguments: List[Json] = Nil) {
  def toJson: Json = obj("id" -> str(id), "title" -> str(title), "arguments" -> arr(arguments*))
}

object MonacoCommand {
  /** The parameter hints shown: what a method's suggestion runs once its caret lands inside `(...)`. */
  val triggerParameterHints: MonacoCommand = MonacoCommand("editor.action.triggerParameterHints")
  /** The suggestions asked for again. */
  val triggerSuggest: MonacoCommand = MonacoCommand("editor.action.triggerSuggest")

  def fromJson(json: Json): MonacoCommand = MonacoCommand(Wire.string(json, "id"), Wire.string(json, "title"),
    json.get("arguments").filter(_.isArr).map(_.asVector.toList).getOrElse(Nil))
}
