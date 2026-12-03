package everyui.qt

/** The apps a spec runs as programs of their own, on a display of the spec's own (QtOnDisplay), on Scala Native: their
  * linked binaries, which the build names (`Test / test / envVars`). */
object SpecApps {
  /** Whether the apps are Scala Native's programs (here, yes). */
  val native: Boolean = true
  /** The example app (everyui.qt.QtApp). */
  def example: Seq[String] = binary("EVERYUI_QT_EXAMPLE")
  /** The Monaco gallery (everyui.monaco.gallery.GalleryQt). */
  def monacoGallery: Seq[String] = binary("EVERYUI_QT_MONACO")
  /** The terminal demo (everyui.terminal.demo.TerminalDemoQt). */
  def terminalDemo: Seq[String] = binary("EVERYUI_QT_TERMINAL")

  private def binary(name: String): Seq[String] = sys.env.get(name).filter(p => new java.io.File(p).isFile) match {
    case Some(p) => Seq(p)
    case None => throw new IllegalStateException(name + " names no linked binary: the build sets it (Test / test / envVars)")
  }
}
