package everyui.monaco

import fabric.*

/** A parameter of a signature, with its documentation in Markdown. Its `label` is its text in the signature's label,
  * or, given `offsets` (`MonacoParameterInformation.at`), where it is there, `[start, end)` in UTF-16 units: an
  * overloaded method whose parameter's text is in its label twice then lights the right one. */
case class MonacoParameterInformation(label: String, documentation: Option[String] = None, offsets: Option[(Int, Int)] = None) {
  def toJson: Json = Wire.obj(
    "label" -> offsets.map { case (start, end) => arr(num(start), num(end)) }.getOrElse(str(label)),
    "documentation" -> Wire.opt(documentation)(d => obj("value" -> str(d), "isTrusted" -> bool(false))))
}

object MonacoParameterInformation {
  /** The parameter at `[start, end)` of its signature's label. */
  def at(start: Int, end: Int, documentation: Option[String] = None): MonacoParameterInformation =
    MonacoParameterInformation("", documentation, Some(start -> end))
}
