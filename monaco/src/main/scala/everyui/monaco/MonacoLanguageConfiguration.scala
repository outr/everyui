package everyui.monaco

import fabric.*

/** How Monaco edits a language: what Toggle comment writes, its brackets, the pairs closed as they are typed or put
  * round a selection, its words and its indentation. A pattern is a regular expression's text. `other` is anything else
  * of a VS Code `language-configuration.json` (`folding`, `onEnterRules`), or the whole of one (`fromJson`). */
case class MonacoLanguageConfiguration(lineComment: Option[String] = None, blockComment: Option[(String, String)] = None,
                                       brackets: List[(String, String)] = Nil,
                                       autoClosingPairs: List[MonacoBracketPair] = Nil,
                                       surroundingPairs: List[MonacoBracketPair] = Nil,
                                       wordPattern: Option[String] = None, increaseIndentPattern: Option[String] = None,
                                       decreaseIndentPattern: Option[String] = None, other: Json = obj()) {
  def toJson: Json = {
    def list(items: List[Json]): Json = if (items.isEmpty) Null else arr(items*)
    val comments = Wire.obj("lineComment" -> Wire.opt(lineComment)(s => str(s)),
      "blockComment" -> Wire.opt(blockComment)(b => arr(str(b._1), str(b._2))))
    val indentation = Wire.obj("increaseIndentPattern" -> Wire.opt(increaseIndentPattern)(s => str(s)),
      "decreaseIndentPattern" -> Wire.opt(decreaseIndentPattern)(s => str(s)))
    Wire.merge(other, Wire.obj("comments" -> (if (comments.asMap.isEmpty) Null else comments),
      "brackets" -> list(brackets.map(b => arr(str(b._1), str(b._2)))),
      "autoClosingPairs" -> list(autoClosingPairs.map(_.toJson)),
      "surroundingPairs" -> list(surroundingPairs.map(_.toJson)), "wordPattern" -> Wire.opt(wordPattern)(s => str(s)),
      "indentationRules" -> (if (indentation.asMap.isEmpty) Null else indentation)))
  }
}

object MonacoLanguageConfiguration {
  /** A VS Code `language-configuration.json`, as it is (without comments in it). */
  def fromJson(json: String): MonacoLanguageConfiguration = MonacoLanguageConfiguration(other = Wire.parse(json))
}
