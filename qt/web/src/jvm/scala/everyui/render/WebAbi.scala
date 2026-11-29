package everyui.render

import everyui.qt.Frame

/** The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp) in Scala's own types. The JVM's
  * edition, over the generated FFM bindings (`WebLib`, in libeveryui_qt_web.so, loaded only by an app that has the
  * module); Scala Native's (web/src/native) has the same calls over its externs. */
object WebAbi {
  def eui_web_prepare(): Unit = WebLib.eui_web_prepare()
  def eui_web_embed(node: Long, url: String, name: String): Unit = Frame(f => WebLib.eui_web_embed(node, f.str(url), f.str(name)))
  def eui_web_run(node: Long, script: String): Unit = Frame(f => WebLib.eui_web_run(node, f.str(script)))
  def eui_web_focus(node: Long, on: Int): Unit = WebLib.eui_web_focus(node, on)
  def eui_web_release(node: Long): Unit = WebLib.eui_web_release(node)
  /** A file asked for by the job `job`: the first `length` of `bytes`, of the type `mime`. */
  def eui_web_reply(job: Long, bytes: Array[Byte], length: Int, mime: String): Unit =
    Frame(f => WebLib.eui_web_reply(job, f.bytes(bytes, length), length.toLong, f.str(mime)))
}
