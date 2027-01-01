package everyui.compiler

import scala.collection.mutable

/** Reading the emitted Swift as text, for the passes over it (SwiftNames, SwiftClosures). */
object SwiftText {
  def word(c: Char): Boolean = c.isLetterOrDigit || c == '_'

  /** Just after the string literal that begins at `from`. */
  def stringEnd(s: String, from: Int): Int = {
    var i = from + 1
    while (s.charAt(i) != '"') i += (if (s.charAt(i) == '\\') 2 else 1)
    i + 1
  }

  /** What stands between the commas from `from` to the bracket that closes it, and where that is. */
  def parts(s: String, from: Int): (List[(Int, Int)], Int) = {
    val found = mutable.ListBuffer[(Int, Int)]()
    var depth = 0
    var start = from
    var i = from
    while (depth >= 0) {
      s.charAt(i) match {
        case '"' => i = stringEnd(s, i) - 1
        case '(' | '[' | '{' => depth += 1
        case ')' | ']' | '}' =>
          depth -= 1
          if (depth < 0 && (i > start || found.nonEmpty)) found += start -> i
        case ',' if depth == 0 =>
          found += start -> i
          start = i + 1
        case _ => ()
      }
      i += 1
    }
    found.toList -> (i - 1)
  }
}
