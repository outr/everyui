package everyui.terminal.demo

import everyui.qt.Host
import everyui.render.Platform
import everyui.terminal.{Terminal, TerminalOptions}
import everyui.ui
import reactify.*

import java.util.Base64

/** The demo's Qt launcher with `--check=stream --stream=<file>`: what a shell printed, recorded with its timing (a line
  * `grid <cols> <rows>`, then a line a read, `<ms since it started> <its bytes in base64>`), written into two terminals
  * side by side laid out to the recording's grid: the left one a read at a time at its moment, as a pty's output comes,
  * the right one all at once. Then each one's text is logged (`[ui] stream left <base64>`, `stream right`), the address
  * at the first `https://` on the left (`stream link <address>`, as a click on it gives it), and where the two are in the
  * window (`stream boxes <x> <y> <x> <y> <width> <height>`, the size both have), and `--shot=` saves the window: drawn alike, the two show the
  * same pixels, whatever the writes' order and timing left painted. */
object TerminalStreamCheck {
  /** What follows once everything is logged: the window saved (`--shot=`). */
  var done: () => Unit = () => ()

  def run(): Unit = {
    val lines = scala.io.Source.fromFile(Host.args.getOrElse("stream", ""), "UTF-8").getLines().toList
      .filterNot(l => l.startsWith("#") || l.trim.isEmpty)
    val grid = lines.head.split(' ')
    val (cols, rows) = (grid(1).toInt, grid(2).toInt)
    val reads = lines.tail.map { l =>
      val at = l.indexOf(' ')
      (l.substring(0, at).toLong, Base64.getDecoder.decode(l.substring(at + 1)))
    }
    val options = TerminalOptions(fontSize = 13.0, cursorBlink = false)
    val left = new Terminal(options)
    val right = new Terminal(options)
    left.openLinks = false
    val gap = 20.0
    List(left, right).foreach { t =>
      t.size.width @= 480.0
      t.size.height @= 480.0
      t.position.top @= gap
      ui.children += t
    }
    left.position.left @= gap
    right.position.left := left.position.left() + left.size.width() + gap
    left.onLink.attach(address => Platform.log("stream link " + address))

    // the focus on neither terminal, so both draw their cursor alike
    val elsewhere = new everyui.component.Container
    elsewhere.size.width @= 1.0
    elsewhere.size.height @= 1.0
    elsewhere.position.top @= 790.0
    elsewhere.focusable @= true
    ui.children += elsewhere
    elsewhere.focus()

    // each laid out to the recording's grid: the box grown or shrunk by the cells it is off by, looked at again a moment
    // later, until the engine fits that grid to it (a box that changes by too little changes no grid, and says nothing)
    def fitted(t: Terminal): Boolean = t.dimensions().exists(s => s.cols == cols && s.rows == rows)
    def fit(t: Terminal): Unit = t.dimensions().foreach { s =>
      if (s.cols != cols) {
        val cell = t.size.width() / s.cols
        t.size.width @= t.size.width() + (cols - s.cols) * cell + (if (s.cols < cols) cell * 0.3 else -cell * 0.3)
      }
      if (s.rows != rows) {
        val cell = t.size.height() / s.rows
        t.size.height @= t.size.height() + (rows - s.rows) * cell + (if (s.rows < rows) cell * 0.3 else -cell * 0.3)
      }
    }
    var tries = 0
    def settle(): Unit = {
      tries += 1
      if (fitted(left) && fitted(right)) Platform.after(0.5, () => play(left, right, reads))
      else if (tries > 40) Platform.log("stream grid never fitted: " + left.dimensions().toString + " " + right.dimensions().toString)
      else {
        fit(left)
        fit(right)
        Platform.after(0.3, () => settle())
      }
    }
    Platform.after(0.3, () => settle())
  }

  private def play(left: Terminal, right: Terminal, reads: List[(Long, Array[Byte])]): Unit = {
    Platform.log("stream grid " + left.dimensions().map(s => s.cols.toString + "x" + s.rows.toString).getOrElse("-"))
    reads.foreach((ms, bytes) => Platform.after(ms / 1000.0, () => left.writeBytes(bytes)))
    right.writeBytes(reads.flatMap(_._2).toArray)
    val end = reads.map(_._1).maxOption.getOrElse(0L) / 1000.0 + 1.0
    Platform.after(end, () => left.read { leftText =>
      Platform.log("stream left " + Base64.getEncoder.encodeToString(leftText.getBytes("UTF-8")))
      right.read { rightText =>
        Platform.log("stream right " + Base64.getEncoder.encodeToString(rightText.getBytes("UTF-8")))
        val textLines = leftText.split('\n').toList
        val row = textLines.indexWhere(_.contains("https://"))
        if (row >= 0) left.linkAt(textLines(row).indexOf("https://") + 8, row)
        Platform.log("stream boxes " + List(left.position.left(), left.position.top(), right.position.left(),
          right.position.top(), math.min(left.size.width(), right.size.width()),
          math.min(left.size.height(), right.size.height())).map(_.toInt.toString).mkString(" "))
        Platform.log("stream done")
        done()
      }
    })
  }
}
