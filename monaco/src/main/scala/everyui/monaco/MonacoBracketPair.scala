package everyui.monaco

import fabric.*

/** What `open` closes with: a bracket pair, or a pair Monaco closes as its start is typed, but not in the kinds of token
  * `notIn` names ("string", "comment"). */
case class MonacoBracketPair(open: String, close: String, notIn: List[String] = Nil) {
  def toJson: Json = Wire.obj("open" -> str(open), "close" -> str(close),
    "notIn" -> (if (notIn.isEmpty) Null else arr(notIn.map(s => str(s))*)))
}
