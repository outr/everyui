package everyui.qt

/** The specs' environment before the layer starts, on the JVM, which cannot change its own: the forked JVM is started
  * with Qt's offscreen platform and its settings and data in a directory of the run's own (`Test / envVars`), which
  * this checks, so no spec ever reaches the desktop or the person's settings. */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = {
    val env = sys.env
    require(env.get("QT_QPA_PLATFORM").contains("offscreen"), "the specs run with QT_QPA_PLATFORM=offscreen")
    require(Seq("XDG_CONFIG_HOME", "XDG_DATA_HOME").forall(v => env.get(v).exists(_.contains("everyui-qt-jvm-spec"))),
      "the specs run with XDG_CONFIG_HOME and XDG_DATA_HOME in a directory of their own")
  }
}
