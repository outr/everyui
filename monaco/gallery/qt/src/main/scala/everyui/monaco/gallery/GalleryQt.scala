package everyui.monaco.gallery

import everyui.qt.{Host, QtDesktop}
import everyui.render.Platform

/** The gallery on the Qt backend, Monaco in Qt WebEngine: `sbt monacoQt/nativeLink`. `--shot=out.png` saves the
  * window `--after=` seconds in (8 by default) and ends; `--demo=<n>` opens that screen; `--busy=<ms>` keeps the drawing
  * thread held that long a turn from the start (QtWalk.busy). */
object GalleryQt {
  /** When the program started, for a check that measures from it (`System.nanoTime`). */
  var started: Long = 0L

  def main(args: Array[String]): Unit = {
    started = System.nanoTime()
    if (args.contains("--readahead=0")) everyui.render.QtWebGuests.readAhead = false
    QtDesktop.launch(args :+ "--size=1440x900", "everyui-monaco gallery", "images/everyui-mark.png") { () =>
      Host.args.get("busy").flatMap(_.toLongOption).foreach(everyui.qt.QtWalk.busy)
      if (Host.args.get("check").contains("input")) MonacoInputCheck.run() else Gallery.main()
      Host.args.get("demo").flatMap(_.toIntOption).foreach(GalleryScreen.choose)
      Host.args.get("shot").foreach { file =>
        Platform.after(Host.args.get("after").flatMap(_.toDoubleOption).getOrElse(8.0), () => {
          Host.screenshot = file
          Platform.frozen()
        })
      }
    }
  }
}
