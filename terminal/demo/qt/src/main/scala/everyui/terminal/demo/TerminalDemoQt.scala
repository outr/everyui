package everyui.terminal.demo

import everyui.qt.{Host, QtDesktop}
import everyui.render.Platform

/** The demo on the Qt backend, xterm.js in Qt WebEngine: `sbt terminalQt/nativeLink`. `--shot=out.png` saves the
  * window `--after=` seconds in (6 by default) and ends; with `--check=stream`, once the stream has been written and
  * read (TerminalStreamCheck). `--check=replies` (TerminalRepliesCheck), `--check=stream` (TerminalStreamCheck),
  * `--check=wheel` (TerminalWheelCheck) and `--check=first` (TerminalFirstCheck: how long the first text takes to show,
  * `--readahead=0` without the guest's files read ahead) and `--check=ground` (TerminalGroundCheck: a program's painted
  * ground at the ground's alpha) run a check's terminal instead of the demo; `--busy=<ms>` keeps
  * the drawing thread held that long a turn from the start (QtWalk.busy). */
object TerminalDemoQt {
  /** When the program started, for a check that measures from it (`System.nanoTime`). */
  var started: Long = 0L

  def main(args: Array[String]): Unit = {
    started = System.nanoTime()
    if (args.contains("--readahead=0")) everyui.render.QtWebGuests.readAhead = false
    QtDesktop.launch(args :+ "--size=1280x800", "everyui-terminal", "images/everyui-mark.png") { () =>
      Host.args.get("busy").flatMap(_.toLongOption).foreach(everyui.qt.QtWalk.busy)
      val check = Host.args.get("check")
      if (check.contains("replies")) TerminalRepliesCheck.run()
      else if (check.contains("stream")) TerminalStreamCheck.run()
      else if (check.contains("wheel")) TerminalWheelCheck.run()
      else if (check.contains("first")) TerminalFirstCheck.run()
      else if (check.contains("ground")) TerminalGroundCheck.run()
      else TerminalDemo.run()
      Host.args.get("shot").foreach { file =>
        def shoot(): Unit = {
          Host.screenshot = file
          Platform.frozen()
        }
        if (check.contains("stream")) TerminalStreamCheck.done = () => Platform.after(0.5, () => shoot())
        else Platform.after(Host.args.get("after").flatMap(_.toDoubleOption).getOrElse(6.0), () => shoot())
      }
    }
  }
}
