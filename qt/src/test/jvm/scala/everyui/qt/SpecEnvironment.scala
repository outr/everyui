package everyui.qt

/** The specs' environment before the layer starts, on the JVM, which cannot change its own: the forked JVM is started
  * with its settings and data in a directory of the run's own (`qtSpecApps`), which this checks, so no spec ever
  * reaches the desktop or the person's settings, and where it draws. The quick renderer (the default, `qtJvm/test` and
  * `qtJvm/quickTest`) is on an X display of the run's own through Qt's xcb, which the run started and names
  * (`QtOnDisplay.quickRun`); any other run (`rasterTest`, `scaledTest`) is Qt's offscreen platform, drawn by raster,
  * asked for by name. */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = {
    val env = sys.env
    val quick = QtOnDisplay.quickRun
    require(env.get("QT_QPA_PLATFORM").contains(if (quick) "xcb" else "offscreen"),
      "the specs run with QT_QPA_PLATFORM=offscreen, or xcb on a display of their own for the quick renderer")
    require(quick || env.get("EVERYUI_QT_RENDERER").contains("raster"),
      "the specs run offscreen with EVERYUI_QT_RENDERER=raster: quick, the default, draws on a display of their own")
    require(Seq("XDG_CONFIG_HOME", "XDG_DATA_HOME").forall(v => env.get(v).exists(_.contains("everyui-qt-jvm-spec"))),
      "the specs run with XDG_CONFIG_HOME and XDG_DATA_HOME in a directory of their own")
  }
}
