package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp) in Scala's own types. Scala Native's
  * edition, over the generated externs (`WebLib`), which go on to the web guests' library as it is loaded
  * (`WebLibrary`, by the first call that needs it); the JVM's (web/src/jvm) has the same calls over FFM. */
object WebAbi {
  def eui_web_prepare(): Unit = WebLib.eui_web_prepare()
  def eui_web_embed(node: Long, url: String, name: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_embed(node, toCString(url), toCString(name)) }
  def eui_web_run(node: Long, script: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_run(node, toCString(script)) }
  def eui_web_focus(node: Long, on: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_focus(node, on)
  def eui_web_release(node: Long): Unit = if (WebLibrary.loaded) WebLib.eui_web_release(node)
  /** A file asked for by the job `job`: the first `length` of `bytes`, of the type `mime`. */
  def eui_web_reply(job: Long, bytes: Array[Byte], length: Int, mime: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_reply(job, bytes.at(0), length.toCSize, toCString(mime)) }
}
