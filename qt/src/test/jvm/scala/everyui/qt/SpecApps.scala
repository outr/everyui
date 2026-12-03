package everyui.qt

/** The apps a spec runs as programs of their own, on a display of the spec's own (QtOnDisplay), on the JVM: a JVM of
  * their own, on the class path the build names (`Test / envVars`). */
object SpecApps {
  /** Whether the apps are Scala Native's programs (here, no: the JVM's). */
  val native: Boolean = false
  /** The example app (everyui.qt.QtApp). */
  def example: Seq[String] = launch("EVERYUI_QT_EXAMPLE_CLASSPATH", "everyui.qt.QtApp")
  /** The Monaco gallery (everyui.monaco.gallery.GalleryQt). */
  def monacoGallery: Seq[String] = launch("EVERYUI_QT_MONACO_CLASSPATH", "everyui.monaco.gallery.GalleryQt")
  /** The terminal demo (everyui.terminal.demo.TerminalDemoQt). */
  def terminalDemo: Seq[String] = launch("EVERYUI_QT_TERMINAL_CLASSPATH", "everyui.terminal.demo.TerminalDemoQt")

  private def launch(name: String, main: String): Seq[String] = sys.env.get(name).filter(_.nonEmpty) match {
    case Some(classpath) =>
      Seq(new java.io.File(System.getProperty("java.home"), "bin/java").getPath, "--enable-native-access=ALL-UNNAMED",
        "-XX:+UseSerialGC", "-Xss8m", "-Deveryui.qt.lib=" + System.getProperty("everyui.qt.lib"), "-cp", classpath, main)
    case None => throw new IllegalStateException(name + " names no class path: the build sets it (Test / envVars)")
  }
}
