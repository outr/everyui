package everyui.render

import everyui.qt.Frame

/** The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp) in Scala's own types. The JVM's
  * edition, over the generated FFM bindings (`WebLib`, in libeveryui_qt_web.so, loaded only by an app that has the
  * module); Scala Native's (web/src/native) has the same calls over its externs. */
object WebAbi {
  def eui_web_embed(node: Long, url: String, name: String): Unit = Frame(f => WebLib.eui_web_embed(node, f.str(url), f.str(name)))
  def eui_web_run(node: Long, script: String): Unit = Frame(f => WebLib.eui_web_run(node, f.str(script)))
  def eui_web_focus(node: Long, on: Int): Unit = WebLib.eui_web_focus(node, on)
  def eui_web_release(node: Long): Unit = WebLib.eui_web_release(node)
  def eui_web_page(node: Long, mark: String): Unit = Frame(f => WebLib.eui_web_page(node, f.str(mark)))
  def eui_web_go(node: Long, url: String): Unit = Frame(f => WebLib.eui_web_go(node, f.str(url)))
  def eui_web_agent(node: Long, agent: String): Unit = Frame(f => WebLib.eui_web_agent(node, f.str(agent)))
  def eui_web_sandbox(node: Long, flags: Int, script: String): Unit =
    Frame(f => WebLib.eui_web_sandbox(node, flags, f.str(script)))
  def eui_web_clear(node: Long, on: Int): Unit = WebLib.eui_web_clear(node, on)
  def eui_web_auth(node: Long, action: Int, value: String): Unit = Frame(f => WebLib.eui_web_auth(node, action, f.str(value)))
  /** Whether the web engine plays a sound or a video of content type `kind`, by its own answer: 1 or 0. */
  def eui_web_plays(kind: String): Int = Frame(f => WebLib.eui_web_plays(f.str(kind)))
  /** A file asked for by the job `job`: the first `length` of `bytes`, of the type `mime`. */
  def eui_web_reply(job: Long, bytes: Array[Byte], length: Int, mime: String): Unit =
    Frame(f => WebLib.eui_web_reply(job, f.bytes(bytes, length), length.toLong, f.str(mime)))
}
