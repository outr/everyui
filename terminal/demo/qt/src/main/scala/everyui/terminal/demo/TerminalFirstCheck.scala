package everyui.terminal.demo

import everyui.render.Platform
import everyui.terminal.{Terminal, TerminalOptions}
import everyui.ui

/** The demo's Qt launcher with `--check=first`: how long a terminal, the first of the program, takes to show its first
  * text. A terminal fills the window with a line written to it at once, before it is made; once its engine holds the
  * line (`read`) and a frame has drawn it, `[ui] first text <ms>` is logged, the time since the program started
  * (TerminalDemoQt.started), and the app ends. QtFirstTextSpec bounds it. */
object TerminalFirstCheck {
  def run(): Unit = {
    val term = new Terminal(TerminalOptions(fontSize = 13.0))
    term.size.width := ui.size.width()
    term.size.height := ui.size.height()
    ui.children += term
    term.write("first text\r\n")
    var asked = false
    term.ready.attach(on => if (on && !asked) {
      asked = true
      term.read { text =>
        if (text.contains("first text")) Platform.after(0.0, () => {
          Platform.log("first text " + ((System.nanoTime() - TerminalDemoQt.started) / 1000000L).toString)
          Platform.log("first served " + everyui.render.QtWebGuests.served)
          Platform.after(0.2, () => Platform.quit())
        })
        else Platform.log("first text missing: " + text)
      }
    })
  }
}
