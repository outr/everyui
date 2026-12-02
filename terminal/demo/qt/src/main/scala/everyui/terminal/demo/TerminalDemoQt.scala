package everyui.terminal.demo

import everyui.qt.{Host, QtDesktop}
import everyui.render.Platform

/** The demo on the Qt backend, xterm.js in Qt WebEngine: `sbt terminalQt/nativeLink`. `--shot=out.png` saves the
  * window `--after=` seconds in (6 by default) and ends; with `--check=stream`, once the stream has been written and
  * read (TerminalStreamCheck). `--check=replies` (TerminalRepliesCheck), `--check=stream` (TerminalStreamCheck) and
  * `--check=wheel` (TerminalWheelCheck) run a check's terminal instead of the demo. */
object TerminalDemoQt {
  def main(args: Array[String]): Unit =
    QtDesktop.launch(args :+ "--size=1280x800", "everyui-terminal", "images/everyui-mark.png") { () =>
      val check = Host.args.get("check")
      if (check.contains("replies")) TerminalRepliesCheck.run()
      else if (check.contains("stream")) TerminalStreamCheck.run()
      else if (check.contains("wheel")) TerminalWheelCheck.run()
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
