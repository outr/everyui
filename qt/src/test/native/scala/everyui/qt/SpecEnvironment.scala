package everyui.qt

import scala.scalanative.posix.stdlib
import scala.scalanative.unsafe.*

/** The spec binary's environment before the layer starts, on Scala Native: Qt's offscreen platform, and the settings
  * and data under `home`, a directory of the run's own. */
object SpecEnvironment {
  def offscreen(home: java.io.File): Unit = Zone.acquire { implicit z =>
    stdlib.setenv(c"QT_QPA_PLATFORM", c"offscreen", 1)
    stdlib.setenv(c"XDG_CONFIG_HOME", toCString(home.getAbsolutePath), 1)
    stdlib.setenv(c"XDG_DATA_HOME", toCString(home.getAbsolutePath), 1)
  }
}
