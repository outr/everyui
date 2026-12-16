package everyui.render

/** A `Range` header read against what is served (WebSandbox.respond): a video in a web view seeks by asking for the
  * bytes from where it wants to play. */
object ByteRange {
  /** The first and last byte `range` asks of `length` bytes (`bytes=a-b`, `bytes=a-`, `bytes=-n`, the last n), the last
    * kept within them; None where it is not one range of bytes (several at once are answered whole, as a server may).
    * A first byte past the end, or after the last, is given as it is, for the answer to refuse (416). */
  def of(range: String, length: Long): Option[(Long, Long)] = {
    val said = range.trim
    if (!said.toLowerCase.startsWith("bytes=") || said.contains(",")) None
    else {
      val spec = said.substring(6).trim
      val dash = spec.indexOf('-')
      if (dash < 0) None
      else try {
        val a = spec.substring(0, dash).trim
        val b = spec.substring(dash + 1).trim
        if (a.isEmpty) {
          if (b.isEmpty) None
          else {
            val n = math.min(b.toLong, length)
            if (n <= 0L) None else Some((length - n, length - 1L))
          }
        }
        else Some((a.toLong, if (b.isEmpty) length - 1L else math.min(b.toLong, length - 1L)))
      } catch { case _: NumberFormatException => None }
    }
  }
}
