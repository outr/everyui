package everyui.qt

import scala.scalanative.posix.stdlib
import scala.scalanative.unsafe.*

/** The spec binary's environment before the layer starts, on Scala Native: the settings and data under `home`, a
  * directory of the run's own, and where it draws. The quick renderer (the default, `test` and `quickTest`) draws with
  * GL, which Qt's offscreen platform has none of: its runs are on an X display of the run's own, which the run started
  * and names (`QtOnDisplay.quickRun`), through Qt's xcb, and never on another. Any other run (`rasterTest`,
  * `scaledTest`, a run with no display of its own) is Qt's offscreen platform, drawn by raster, asked for by name. */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = Zone.acquire { implicit z =>
    val quick = QtOnDisplay.quickRun
    stdlib.setenv(c"QT_QPA_PLATFORM", if (quick) c"xcb" else c"offscreen", 1)
    if (!quick) stdlib.setenv(c"EVERYUI_QT_RENDERER", c"raster", 1)
    stdlib.setenv(c"XDG_CONFIG_HOME", toCString(home.getAbsolutePath), 1)
    stdlib.setenv(c"XDG_DATA_HOME", toCString(home.getAbsolutePath), 1)
  }
}
