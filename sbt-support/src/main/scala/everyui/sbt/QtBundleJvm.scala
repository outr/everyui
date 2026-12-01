package everyui.sbt

import java.io.File

/** The JVM edition's part of a Qt bundle (QtBundle): the app's jars (app/), the Qt layer's libraries built against the
  * bundled Qt (lib/: libeveryui_qt.so and the rest), the class the launcher runs, and the JVM options it adds. */
final case class QtBundleJvm(jars: Seq[File], libraries: Seq[File], mainClass: String, javaOptions: Seq[String])
