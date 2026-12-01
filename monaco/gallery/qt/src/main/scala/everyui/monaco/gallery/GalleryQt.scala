package everyui.monaco.gallery

import everyui.qt.{Host, QtDesktop}
import everyui.render.Platform

/** The gallery on the Qt backend, Monaco in Qt WebEngine: `sbt monacoQt/nativeLink`. `--shot=out.png` saves the
  * window `--after=` seconds in (8 by default) and ends; `--demo=<n>` opens that screen. */
object GalleryQt {
  def main(args: Array[String]): Unit =
    QtDesktop.launch(args :+ "--size=1440x900", "everyui-monaco gallery", "images/everyui-mark.png") { () =>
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
