package everyui.terminal.demo

import everyui.qt.Host
import everyui.render.Platform
import everyui.terminal.{Terminal, TerminalOptions}
import everyui.ui

/** The demo's Qt launcher with `--check=wheel`: a terminal filling the window with three hundred lines written into it,
  * so it has scrollback, and how far the view is scrolled back logged as it changes (`wheel back <lines>`), once it has
  * logged `wheel ready`: for a check turning the wheel over it (QtGuestWheelSpec), whose lines a notch are compared with
  * the same xterm.js in Chrome. With `--mouse=1` the program asks for the mouse's reports instead (`ESC [ ? 1000 h`,
  * SGR's `ESC [ ? 1006 h`), as tmux or vim with the mouse on does, and the wheel's reports it is sent are counted
  * (`wheel reports <count>`): a page's distance, which xterm.js turns into lines of its own. */
object TerminalWheelCheck {
  /** The lines written, `line 1` to `line 300`. */
  val text: String = (1 to 300).map(i => "line " + i.toString).mkString("\r\n")

  /** What turns the mouse's reports on, in SGR's form. */
  val mouseOn: String = "\u001b[?1000h\u001b[?1006h"

  def run(): Unit = {
    val term = new Terminal(TerminalOptions(fontSize = 13.0))
    term.size.width := ui.size.width()
    term.size.height := ui.size.height()
    ui.children += term
    term.scrolledBack.attach(back => Platform.log("wheel back " + back.toString))
    val mouse = Host.args.get("mouse").contains("1")
    var reports = 0
    term.onInput.attach { data =>
      // a wheel's report: button 64 (up) or 65 (down), SGR's `ESC [ < 64 ; x ; y M`
      val now = data.split("\u001b\\[<").count(r => r.startsWith("64;") || r.startsWith("65;"))
      if (now > 0) {
        reports += now
        Platform.log("wheel reports " + reports.toString)
      }
    }
    var started = false
    term.ready.attach(on => if (on && !started) {
      started = true
      term.write(text)
      if (mouse) term.write(mouseOn)
      Platform.after(1.0, () => Platform.log("wheel ready"))
    })
  }
}
