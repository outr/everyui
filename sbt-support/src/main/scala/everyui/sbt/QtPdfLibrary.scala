package everyui.sbt

import java.io.File

/** The PDFs' library of a Scala Native app on the Qt backend with players (everyui-qt-media): its C++
  * (everyui_qt_pdf.cpp, which everyui-qt-media's jar carries out of the way of Scala Native's own compile) built against
  * the machine's Qt PDF as libeveryui_qt_pdf.so, which the app's link embeds in the binary as a resource, and the program
  * opens as its first PdfView needs it (everyui.render.PdfLibrary). So the binary links no Qt PDF: a machine without it
  * plays its videos and sounds, and a PdfView says it has no renderer. Built as QtWebLibrary is (QtModuleLibrary). */
object QtPdfLibrary {
  val module: QtModuleLibrary = QtModuleLibrary("QtPdfLibrary", "everyui-qt-pdf/everyui_qt_pdf.cpp",
    "everyui-qt-pdf/libeveryui_qt_pdf.so", Seq("Qt6Widgets", QtPackages.pdf), QtPackages.pdf)

  val source: String = module.source
  val library: String = module.library

  /** The library built from `classpath`'s C++ into `out` (QtModuleLibrary.build); None where the class path carries no
    * everyui-qt-media. */
  def build(classpath: Seq[File], compiler: File, out: File, work: File, log: String => Unit,
            pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[File] =
    module.build(classpath, compiler, out, work, log, pkgConfig)
}
