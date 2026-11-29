package everyui.render

import scala.scalanative.unsafe.*

/** The web guests' part of the ABI (everyui.h; everyui_qt_web.cpp), linked only with Qt WebEngine. */
@extern object WebAbi {
  def eui_web_prepare(): Unit = extern
  def eui_web_embed(node: Long, url: CString, name: CString): Unit = extern
  def eui_web_run(node: Long, script: CString): Unit = extern
  def eui_web_focus(node: Long, on: CInt): Unit = extern
  def eui_web_release(node: Long): Unit = extern
  def eui_web_reply(job: Long, bytes: Ptr[Byte], length: CSize, mime: CString): Unit = extern
}
