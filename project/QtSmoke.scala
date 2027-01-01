import sbt.*

import scala.sys.process.*

/** The example's demos the Qt smoke walks (qt/qtSmoke on Scala Native; qtJvm/qtSmoke on the JVM, and
  * qtJvm/qtNativeImageSmoke on a native image of it): each shown, two Tabs pressed, a screenshot taken, quit. */
object QtSmoke {
  val demos: Seq[String] = Seq("animation", "widgets", "input", "chat", "markdown", "logs", "tabs", "menus", "charts",
    "dispose", "richlist", "icons", "sliders", "dates", "colors", "blocks", "typing", "drawer", "panes", "sidebar",
    "looks", "taps")

  /** Every demo walked by `command` (the app's launch, its arguments after it) from `root`, under Qt's offscreen
    * platform and with no bus of the desktop's, a screenshot of each in `out`: the demos that ended badly, logged an
    * error or saved no picture. */
  def walk(command: Seq[String], root: File, out: File, log: String => Unit): Seq[String] = {
    IO.delete(out)
    IO.createDirectory(out)
    demos.filter { demo =>
      val shot = out / (demo + ".png")
      val lines = scala.collection.mutable.Buffer.empty[String]
      val walk = "wait:1.5;key:Tab;key:Tab;wait:0.5;shot:" + shot.getAbsolutePath + ";quit"
      val code = Process(command ++ Seq("--size=1280x800", "--demo=" + demo, "--assets=" + (root / "assets").getAbsolutePath,
        "--walk=" + walk), root, "QT_QPA_PLATFORM" -> "offscreen",
        "DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-qt-smoke-bus").!(ProcessLogger(l => lines += l, l => lines += l))
      val errors = lines.filter(l => l.contains("[ui] ERROR") || l.startsWith("Exception in thread") ||
        l.contains("an event failed") || l.contains("Fatal error"))
      val bad = code != 0 || !shot.isFile || errors.nonEmpty
      log((if (bad) "FAILED " else "ok     ") + demo + (if (errors.nonEmpty) ": " + errors.head else "") +
        (if (bad && errors.isEmpty) ": exit " + code + " " + lines.takeRight(5).mkString(" | ") else ""))
      bad
    }
  }
}
