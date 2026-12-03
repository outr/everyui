package everyui.sbt

import java.io.File

/** The web guests' library of a Scala Native app on the Qt backend with embeds (everyui-qt-web): its C++
  * (everyui_qt_web.cpp, which everyui-qt-web's jar carries out of the way of Scala Native's own compile) built against
  * the machine's Qt WebEngine as libeveryui_qt_web.so, which the app's link embeds in the binary as a resource, and the
  * program opens as its first guest is made (everyui.render.WebLibrary). So the binary links no Qt WebEngine, and a
  * window that never makes a guest maps none of it. The library calls the Qt layer's own functions in the program,
  * which its link exports (`exportOptions`). EveryUIQtPlugin builds it as a link asks for its class path; the build is
  * QtModuleLibrary's, as the PDFs' library's (QtPdfLibrary). */
object QtWebLibrary {
  /** What the library links: Qt WebEngine's widgets (raster's guests) and its Quick (the quick renderer's), and Qt's
    * under them. */
  val module: QtModuleLibrary = QtModuleLibrary("QtWebLibrary", "everyui-qt-web/everyui_qt_web.cpp",
    "everyui-qt-web/libeveryui_qt_web.so", Seq("Qt6Widgets") ++ QtPackages.web, QtPackages.webEngine)

  /** Where the C++ and the library are among the resources, and the headers it needs (everyui-qt's). */
  val source: String = module.source
  val library: String = module.library
  val headers: Seq[String] = QtModuleLibrary.headers
  val packages: Seq[String] = module.packages

  /** The program's link options: the Qt layer's own functions and data (namespace eui) exported for the library. */
  val exportOptions: Seq[String] = QtModuleLibrary.exportOptions

  /** `path` from the first of `classpath` (directories and jars) that has it. */
  def find(classpath: Seq[File], path: String): Option[Array[Byte]] = QtModuleLibrary.find(classpath, path)

  /** The library built from `classpath`'s C++ into `out` (QtModuleLibrary.build); None where the class path carries no
    * web guests. */
  def build(classpath: Seq[File], compiler: File, out: File, work: File, log: String => Unit,
            pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[File] =
    module.build(classpath, compiler, out, work, log, pkgConfig)
}
