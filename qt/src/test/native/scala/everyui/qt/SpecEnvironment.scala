package everyui.qt

import scala.scalanative.posix.stdlib
import scala.scalanative.unsafe.*

/** The spec binary's environment before the layer starts, on Scala Native: Qt's offscreen platform, and the settings
  * and data under `home`, a directory of the run's own. A run of the quick renderer (`qt/quickTest`) draws with GL,
  * which the offscreen platform has none of: it is on an X display of the run's own, which the run started and names
  * (`QtOnDisplay.quickRun`), through Qt's xcb, and never on another. */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = Zone.acquire { implicit z =>
    stdlib.setenv(c"QT_QPA_PLATFORM", if (QtOnDisplay.quickRun) c"xcb" else c"offscreen", 1)
    stdlib.setenv(c"XDG_CONFIG_HOME", toCString(home.getAbsolutePath), 1)
    stdlib.setenv(c"XDG_DATA_HOME", toCString(home.getAbsolutePath), 1)
  }
}
