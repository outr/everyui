package everyui.monaco

import fabric.*
import fabric.rw.*

/** `range` of a document replaced by `text` (an insertion where the range is empty): an auto-import a suggestion
  * brings, a formatter's change, a file's part of a rename. Monaco's `TextEdit`. */
case class MonacoTextEdit(range: MonacoRange, text: String) {
  def toJson: Json = obj("range" -> range.json, "text" -> str(text))
}

object MonacoTextEdit {
  /** An insertion of `text` at `position`. */
  def insert(position: MonacoPosition, text: String): MonacoTextEdit = MonacoTextEdit(MonacoRange.collapsed(position), text)

  def fromJson(json: Json): MonacoTextEdit = MonacoTextEdit(json("range").as[MonacoRange], Wire.string(json, "text"))

  def json(edits: List[MonacoTextEdit]): Json = arr(edits.map(_.toJson)*)

  def list(json: Option[Json]): List[MonacoTextEdit] = json.filter(_.isArr).map(_.asVector.toList.map(fromJson)).getOrElse(Nil)

  /** `edits` made in `text`, each range as it was before any of them: the text after, or none if a range is outside
    * the text or two overlap, so nothing is made by halves. Lines end in `\n` or `\r\n`; columns count UTF-16 units, as
    * Monaco's do. */
  def applyTo(text: String, edits: List[MonacoTextEdit]): Option[String] = {
    // where each line starts, and where its content ends (before its line end)
    var starts = List(0)
    var ends: List[Int] = Nil
    var i = 0
    while (i < text.length) {
      if (text.charAt(i) == '\n') {
        ends = (if (i > 0 && text.charAt(i - 1) == '\r') i - 1 else i) :: ends
        starts = (i + 1) :: starts
      }
      i += 1
    }
    ends = text.length :: ends
    val lineStarts = starts.reverse.toVector
    val lineEnds = ends.reverse.toVector
    def offset(line: Int, column: Int): Option[Int] =
      if (line < 1 || line > lineStarts.length || column < 1) None
      else {
        val at = lineStarts(line - 1) + column - 1
        if (at > lineEnds(line - 1)) None else Some(at)
      }
    val placed = edits.map(e => (offset(e.range.startLine, e.range.startColumn), offset(e.range.endLine, e.range.endColumn), e.text))
    if (placed.exists(p => p._1.isEmpty || p._2.isEmpty || p._1.get > p._2.get)) None
    else {
      val sorted = placed.map(p => (p._1.get, p._2.get, p._3)).sortBy(p => (p._1, p._2))
      val overlaps = sorted.zip(sorted.drop(1)).exists { case (a, b) => b._1 < a._2 }
      if (overlaps) None
      else {
        val out = new StringBuilder
        var from = 0
        sorted.foreach { case (start, end, inserted) =>
          out.append(text.substring(from, start)).append(inserted)
          from = end
        }
        out.append(text.substring(from))
        Some(out.toString)
      }
    }
  }
}
