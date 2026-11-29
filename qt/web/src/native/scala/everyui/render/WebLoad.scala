package everyui.render

import scala.scalanative.unsafe.*

/** The call that opens the web guests' library (everyui_qt_web_load.cpp), Scala Native's own: not part of the ABI
  * (everyui.h), which the library itself carries. */
@extern
object WebLoad {
  def eui_web_load(bytes: Ptr[Byte], length: CSize): CInt = extern
}
