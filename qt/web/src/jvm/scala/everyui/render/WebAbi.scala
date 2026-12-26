package everyui.render

import everyui.qt.Frame

/** The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp) in Scala's own types. The JVM's
  * edition, over the generated FFM bindings (`WebLib`, in libeveryui_qt_web.so, loaded only by an app that has the
  * module); Scala Native's (web/src/native) has the same calls over its externs. */
object WebAbi {
  /** Whether the web guests' library is there: on the JVM, always (its natives come with the module). */
  def available: Boolean = true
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
  /** What a WebView's page is drawn on where it is not clear: `rgb` as 0xrrggbb. */
  def eui_web_ground(node: Long, rgb: Int): Unit = WebLib.eui_web_ground(node, rgb)
  /** Whether the program is asked of each navigation of the page's top document (`Ids.WebAsk`). */
  def eui_web_asks(node: Long, on: Int): Unit = WebLib.eui_web_asks(node, on)
  /** The page in a profile of its own, gone after it (1), or the shared one (0). */
  def eui_web_fresh(node: Long, on: Int): Unit = WebLib.eui_web_fresh(node, on)
  /** The colour scheme ("light" or "dark") sandboxed pages' frames are in: the theme's, followed as it changes. */
  def eui_web_scheme(scheme: String): Unit = Frame(f => WebLib.eui_web_scheme(f.str(scheme)))
  def eui_web_auth(node: Long, action: Int, value: String): Unit = Frame(f => WebLib.eui_web_auth(node, action, f.str(value)))
  /** Whether the web engine plays a sound or a video of content type `kind`, by its own answers, never waited for: 1 or 0. */
  def eui_web_plays(kind: String): Int = Frame(f => WebLib.eui_web_plays(f.str(kind)))
  def eui_web_call(url: String): Unit = Frame(f => WebLib.eui_web_call(f.str(url)))
  def eui_web_call_run(script: String): Unit = Frame(f => WebLib.eui_web_call_run(f.str(script)))
  def eui_web_call_answer(ask: Int, allow: Int): Unit = WebLib.eui_web_call_answer(ask, allow)
  def eui_web_call_screen(ask: Int, kind: Int, index: Int): Unit = WebLib.eui_web_call_screen(ask, kind, index)
  def eui_web_tile(node: Long): Unit = WebLib.eui_web_tile(node)
  /** The engine asked what it plays now, its answers kept (`eui_web_plays`). */
  def eui_web_prepare_plays(): Unit = WebLib.eui_web_prepare_plays()
  def eui_web_warm(): Unit = WebLib.eui_web_warm()
  /** A spec's: the guest's picture lost, and no frame asked of its page (1) until told to be (0). */
  def eui_web_lose(node: Long, on: Int): Int = WebLib.eui_web_lose(node, on)
  /** Whether the engine's own answers are in: 1, or 0 while what every Chromium plays answers. */
  def eui_web_plays_known(): Int = WebLib.eui_web_plays_known()
  /** A file asked for by the job `job`: the first `length` of `bytes`, of the type `mime`. */
  def eui_web_reply(job: Long, bytes: Array[Byte], length: Int, mime: String): Unit =
    Frame(f => WebLib.eui_web_reply(job, f.bytes(bytes, length), length.toLong, f.str(mime)))
}
