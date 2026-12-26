package everyui.render

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp) in Scala's own types. Scala Native's
  * edition, over the generated externs (`WebLib`), which go on to the web guests' library as it is loaded
  * (`WebLibrary`, by the first call that needs it); the JVM's (web/src/jvm) has the same calls over FFM. */
object WebAbi {
  /** Whether the web guests' library opened (`WebLibrary`). */
  def available: Boolean = WebLibrary.loaded
  def eui_web_embed(node: Long, url: String, name: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_embed(node, toCString(url), toCString(name)) }
  def eui_web_run(node: Long, script: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_run(node, toCString(script)) }
  def eui_web_focus(node: Long, on: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_focus(node, on)
  def eui_web_release(node: Long): Unit = if (WebLibrary.loaded) WebLib.eui_web_release(node)
  def eui_web_page(node: Long, mark: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_page(node, toCString(mark)) }
  def eui_web_go(node: Long, url: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_go(node, toCString(url)) }
  def eui_web_agent(node: Long, agent: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_agent(node, toCString(agent)) }
  def eui_web_sandbox(node: Long, flags: Int, script: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_sandbox(node, flags, toCString(script)) }
  def eui_web_clear(node: Long, on: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_clear(node, on)
  /** What a WebView's page is drawn on where it is not clear: `rgb` as 0xrrggbb. */
  def eui_web_ground(node: Long, rgb: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_ground(node, rgb)
  /** Whether the program is asked of each navigation of the page's top document (`Ids.WebAsk`). */
  def eui_web_asks(node: Long, on: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_asks(node, on)
  /** The page in a profile of its own, gone after it (1), or the shared one (0). */
  def eui_web_fresh(node: Long, on: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_fresh(node, on)
  /** The colour scheme ("light" or "dark") sandboxed pages' frames are in: the theme's, followed as it changes. */
  def eui_web_scheme(scheme: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_scheme(toCString(scheme)) }
  def eui_web_auth(node: Long, action: Int, value: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_auth(node, action, toCString(value)) }
  /** Whether the web engine plays a sound or a video of content type `kind`, by its own answers, never waited for: 1 or 0. */
  def eui_web_plays(kind: String): Int = if (!WebLibrary.loaded) 0
    else Zone.acquire { implicit z => WebLib.eui_web_plays(toCString(kind)) }
  def eui_web_call(url: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_call(toCString(url)) }
  def eui_web_call_run(script: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_call_run(toCString(script)) }
  def eui_web_call_answer(ask: Int, allow: Int): Unit = if (WebLibrary.loaded) WebLib.eui_web_call_answer(ask, allow)
  def eui_web_call_screen(ask: Int, kind: Int, index: Int): Unit = if (WebLibrary.loaded)
    WebLib.eui_web_call_screen(ask, kind, index)
  def eui_web_tile(node: Long): Unit = if (WebLibrary.loaded) WebLib.eui_web_tile(node)
  /** The engine asked what it plays now, its answers kept (`eui_web_plays`). */
  def eui_web_prepare_plays(): Unit = if (WebLibrary.loaded) WebLib.eui_web_prepare_plays()
  def eui_web_warm(): Unit = if (WebLibrary.loaded) WebLib.eui_web_warm()
  /** A spec's: the guest's picture lost, and no frame asked of its page (1) until told to be (0). */
  def eui_web_lose(node: Long, on: Int): Int = if (!WebLibrary.loaded) 0 else WebLib.eui_web_lose(node, on)
  /** Whether the engine's own answers are in: 1, or 0 while what every Chromium plays answers. */
  def eui_web_plays_known(): Int = if (!WebLibrary.loaded) 0 else WebLib.eui_web_plays_known()
  /** A file asked for by the job `job`: the first `length` of `bytes`, of the type `mime`. */
  def eui_web_reply(job: Long, bytes: Array[Byte], length: Int, mime: String): Unit = if (WebLibrary.loaded)
    Zone.acquire { implicit z => WebLib.eui_web_reply(job, bytes.at(0), length.toCSize, toCString(mime)) }
}
