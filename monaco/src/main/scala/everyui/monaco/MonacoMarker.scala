package everyui.monaco

import fabric.*

/** A diagnostic on the text (an error, a warning): a squiggle, a hover, a mark in the overview ruler. `source` says
  * where it came from, `code` what it is (a link when `codeHref` is given). Monaco's `IMarkerData`. */
case class MonacoMarker(range: MonacoRange, severity: MonacoMarkerSeverity, message: String, source: Option[String] = None,
                        code: Option[String] = None, codeHref: Option[String] = None, tags: List[MonacoMarkerTag] = Nil,
                        relatedInformation: List[MonacoRelatedInformation] = Nil) {
  def toJson: Json = Wire.obj(
    "startLine" -> num(range.startLine), "startColumn" -> num(range.startColumn), "endLine" -> num(range.endLine),
    "endColumn" -> num(range.endColumn), "severity" -> num(severity.wire), "message" -> str(message),
    "source" -> Wire.opt(source)(str),
    "code" -> Wire.opt(code)(c => codeHref.map(h => obj("value" -> str(c), "target" -> str(h))).getOrElse(str(c))),
    "tags" -> (if (tags.isEmpty) Null else arr(tags.map(t => num(t.wire))*)),
    "relatedInformation" -> (if (relatedInformation.isEmpty) Null else arr(relatedInformation.map(_.toJson)*)))
}

object MonacoMarker {
  /** A marker read as `toJson` writes it: one Monaco gives back (a code action's context, the diagnostics it fixes). */
  def fromJson(json: Json): MonacoMarker = {
    def text(key: String): Option[String] = json.get(key).filter(_.isStr).map(_.asString)
    def at(j: Json): MonacoRange = MonacoRange(Wire.int(j, "startLine"), Wire.int(j, "startColumn"), Wire.int(j, "endLine"),
      Wire.int(j, "endColumn"))
    val code = json.get("code")
    MonacoMarker(at(json), MonacoMarkerSeverity.fromWire(Wire.int(json, "severity")), Wire.string(json, "message"),
      text("source"),
      code.flatMap(c => if (c.isStr) Some(c.asString) else if (c.isNum) Some(c.asInt.toString)
        else c.get("value").filter(_.isStr).map(_.asString)),
      code.flatMap(_.get("target")).filter(_.isStr).map(_.asString),
      json.get("tags").filter(_.isArr).map(_.asVector.toList.filter(_.isNum).flatMap(t =>
        MonacoMarkerTag.values.find(_.wire == t.asInt))).getOrElse(Nil),
      json.get("relatedInformation").filter(_.isArr).map(_.asVector.toList.map(r =>
        MonacoRelatedInformation(Wire.string(r, "resource"), at(r), Wire.string(r, "message")))).getOrElse(Nil))
  }
}
