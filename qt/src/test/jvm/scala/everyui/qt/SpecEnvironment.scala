package everyui.qt

/** The specs' environment before the layer starts, on the JVM, which cannot change its own: the forked JVM is started
  * with Qt's offscreen platform and its settings and data in a directory of the run's own (`Test / envVars`), which
  * this checks, so no spec ever reaches the desktop or the person's settings. A run of the quick renderer
  * (`qtJvm/quickTest`) is on an X display of the run's own through Qt's xcb instead, which the run started and names
  * (`QtOnDisplay.quickRun`). */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = {
    val env = sys.env
    require(env.get("QT_QPA_PLATFORM").contains(if (QtOnDisplay.quickRun) "xcb" else "offscreen"),
      "the specs run with QT_QPA_PLATFORM=offscreen, or xcb on a display of their own for the quick renderer")
    require(Seq("XDG_CONFIG_HOME", "XDG_DATA_HOME").forall(v => env.get(v).exists(_.contains("everyui-qt-jvm-spec"))),
      "the specs run with XDG_CONFIG_HOME and XDG_DATA_HOME in a directory of their own")
  }
}
