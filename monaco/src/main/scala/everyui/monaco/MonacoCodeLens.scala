package everyui.monaco

import fabric.*
import fabric.rw.*

/** A line of the app's own above the text at `range` (its first line), pressed to do something ("Run | Debug" over a
  * test). `title` may hold Monaco's icons (`"$(play) Run"`, `"$(loading~spin) Running"`); one given empty is filled in
  * by the provider's `resolveCodeLens` as it comes into view. `data` is the app's own, given back untouched. */
case class MonacoCodeLens(range: MonacoRange, title: String = "", tooltip: Option[String] = None,
                          data: Option[String] = None) {
  def toJson: Json = Wire.obj("range" -> range.json, "title" -> str(title), "tooltip" -> Wire.opt(tooltip)(str),
    "data" -> Wire.opt(data)(str))
}

object MonacoCodeLens {
  /** A lens read back as `toJson` wrote it: what the bridge gives back once it is pressed. */
  def fromJson(json: Json): MonacoCodeLens = {
    def text(key: String): Option[String] = json.get(key).filter(_.isStr).map(_.asString)
    MonacoCodeLens(json.get("range").filter(_.isObj).map(_.as[MonacoRange]).getOrElse(MonacoRange(1, 1, 1, 1)),
      Wire.string(json, "title"), text("tooltip"), text("data"))
  }
}
