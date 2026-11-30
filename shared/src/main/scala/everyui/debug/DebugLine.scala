package everyui.debug

/** What `Debug` said: its `category`, the `reason` it was said for (`slow frame`, `undisposed`, `motion off-screen`),
  * the `owner` it is about (a component's path from its screen, `HomeScreen > Column#2 > Spinner`; an address; ""
  * where it is about the whole app), its numbers and words (`fields`, in order) and when (`at`, ms since 1970).
  * `line` is how the platform's log has it:
  * {{{
  *   [debug perf] slow frame | HomeScreen > Transcript > Column#0 | ms=84.3 update=40.1 layout=31.0 measure=6.2
  *     draw=44.2 placed=12 cause=...
  * }}} */
case class DebugLine(category: DebugCategory, reason: String, owner: String, fields: List[(String, String)], at: Long) {
  /** The value of `name` among the fields, or "". */
  def field(name: String): String = fields.find(_._1 == name).map(_._2).getOrElse("")

  /** Its reason, owner and fields in a line. */
  def text: String = {
    var s = reason
    if (owner.nonEmpty) s = s + " | " + owner
    if (fields.nonEmpty) s = s + " |" + fields.map(f => " " + f._1 + "=" + f._2).mkString("")
    s
  }

  /** The line as the log has it: `[debug <category>] ` and the text. */
  def line: String = "[debug " + Debug.nameOf(category) + "] " + text
}
