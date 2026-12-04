package everyui.qt

import java.io.File

/** Where a Qt spec keeps what it writes (its apps' logs, Chrome's profiles, pictures): `path` under the build's target,
  * in a directory of the edition's own (`target/qt-native/`, `target/qt-jvm/`). Both editions' specs run from the
  * build's directory, and a release check runs both editions at once: in one directory, each truncated the other's app
  * logs as it started the same spec (a run of NULs, then the other app's lines, in a log a spec read), took the other's
  * Chrome profile, and emptied the other's call directory under its running app. */
object SpecTarget {
  def apply(path: String): File =
    new File("target/" + (if (SpecApps.native) "qt-native" else "qt-jvm") + "/" + path).getAbsoluteFile
}
