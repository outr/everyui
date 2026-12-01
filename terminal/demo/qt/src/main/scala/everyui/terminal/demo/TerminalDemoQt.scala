package everyui.terminal.demo

import everyui.qt.{Host, QtDesktop}
import everyui.render.Platform

/** The demo on the Qt backend, xterm.js in Qt WebEngine: `sbt terminalQt/nativeLink`. `--shot=out.png` saves the
  * window `--after=` seconds in (6 by default) and ends. */
object TerminalDemoQt {
  def main(args: Array[String]): Unit =
    QtDesktop.launch(args :+ "--size=1280x800", "everyui-terminal", "images/everyui-mark.png") { () =>
      if (Host.args.get("check").contains("replies")) TerminalRepliesCheck.run() else TerminalDemo.run()
      Host.args.get("shot").foreach { file =>
        Platform.after(Host.args.get("after").flatMap(_.toDoubleOption).getOrElse(6.0), () => {
          Host.screenshot = file
          Platform.frozen()
        })
      }
    }
}
