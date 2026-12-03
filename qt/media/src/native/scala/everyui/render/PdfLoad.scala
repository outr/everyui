package everyui.render

import scala.scalanative.unsafe.*

/** The call that opens the PDFs' library (everyui_qt_pdf_load.cpp), Scala Native's own: not part of the ABI
  * (everyui.h), which the library itself carries. */
@extern
object PdfLoad {
  def eui_pdf_load(bytes: Ptr[Byte], length: CSize): CInt = extern
}
