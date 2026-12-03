package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The PDFs' library (libeveryui_qt_pdf.so, over Qt PDF), which sbt-everyui builds as the app links and embeds in the
  * binary as a resource: opened from those bytes as the first PdfView needs it, so the binary links no Qt PDF and a
  * machine without it still plays (the players are linked, Qt Multimedia with them). */
object PdfLibrary {
  /** Where the library is among the resources. */
  val resource = "/everyui-qt-pdf/libeveryui_qt_pdf.so"

  /** Whether it is open: tried once, and said once on the log where it is not (a PdfView then says it has no
    * renderer). */
  lazy val loaded: Boolean = {
    val bytes = Option(getClass.getResourceAsStream(resource)).map(in => try in.readAllBytes() finally in.close())
    bytes match {
      case Some(b) if b.nonEmpty =>
        val ok = PdfLoad.eui_pdf_load(b.at(0), b.length.toCSize) == 0
        if (!ok) Platform.log("the PDFs' library did not load (why is on stderr; Qt PDF installed?): PDFs have no renderer")
        ok
      case _ =>
        Platform.log("the PDFs' library is not in this build (" + resource + "): PDFs have no renderer")
        false
    }
  }
}
