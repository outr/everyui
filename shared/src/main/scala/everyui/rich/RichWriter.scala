package everyui.rich

/** Text written a piece at a time, and how long it is so far: gathered as pieces and joined once, where a
  * StringBuilder is not on every backend (the Roku compiler has none). */
private[rich] final class RichWriter {
  private var pieces = Vector.empty[String]
  private var written = 0

  def add(s: String): Unit = {
    pieces = pieces :+ s
    written += s.length
  }

  def length: Int = written

  def text: String = pieces.mkString
}
