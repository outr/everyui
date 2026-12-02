package everyui.passkey

import everyui.Window
import everyui.i18n.Words
import everyui.push.PushJson
import everyui.render.Platform

import java.nio.charset.StandardCharsets.UTF_8

/** Passkeys on a desktop whose system has none for an app to ask (Linux has no WebAuthn of its own; the Qt backend and
  * the JavaFX desktop), handed to the person's own browser on the app's own origin: the app's passkey page
  * (`Passkeys.browserPage`, the page `everyui.seo.PasskeyPage` writes, served by the app's server) is opened in the
  * system's browser (xdg-open, or the OpenURI portal inside Flatpak: `Platform.openUrl`) with the request in its
  * address's fragment, which never reaches a server: whether to make a passkey or sign in with one, the server's options,
  * the words to say in the app's language, and where to answer. The browser runs the WebAuthn ceremony on the app's
  * origin, with whatever it has: the platform's passkeys, a phone (hybrid), a security key; the credential carries the
  * app's real origin, so the server verifies it unchanged.
  *
  * The answer comes back as RFC 8252 has a native app's: to 127.0.0.1, at a port taken for this request alone, which
  * the app listens on, bound to it by a state of 128 random bits the page sends back. An answer with another state is
  * refused (and the request goes on waiting); the first with its own ends it, and the port is let go, so the same
  * answer again finds no one (a replay). Nothing heard in its time (the options' timeout and a minute for the person to
  * reach the browser, else five minutes; ten at most) is PasskeyCancelled, as is a request another replaces: one at a
  * time. With its answer the window that asked is brought to the front. */
object BrowserPasskeys {
  /** The path the answer comes back to on the loopback. */
  val Answer: String = "/everyui-passkey"

  /** What opens the browser at the page: the system's (`Platform.openUrl`), or a spec's stub in its place. */
  @volatile private[everyui] var opener: String => Unit = url => Platform.openUrl(url)
  /** How long a request waits, in seconds, in place of what its options say: a spec's. */
  @volatile private[everyui] var waitFor: Option[Double] = None

  private var waiting: Option[BrowserPasskeyRequest] = None

  /** Whether passkeys are handed to the browser here: the app named its passkey page. */
  def ready: Boolean = page.nonEmpty

  private def page: String = Passkeys.browserPage().trim

  /** A passkey made (`create`) or signed in with (`get`) in the browser, `app` the app's name as the page says it. */
  def start(mode: String, options: String, app: String, done: PasskeyResult => Unit): Unit =
    if (!ready) done(PasskeyResult.PasskeyUnsupported)
    else {
      waiting.foreach(_.cancel())
      val asking = Window.current
      val words = (key: String) => Words(key).replace("{app}", app)
      val request = new BrowserPasskeyRequest(seconds(options), words, (result, fromBrowser) => {
        waiting = waiting.filterNot(_.answered)
        // back from the browser: the window that asked in front again
        if (fromBrowser) asking.raise()
        done(result)
      })
      waiting = Some(request)
      val url = address(page, mode, options, request, words)
      try opener(url)
      catch {
        case t: Throwable =>
          Platform.logError("Passkeys: the browser would not open", t)
          request.fail("the browser would not open")
      }
    }

  /** The page's address with the request in its fragment: `everyui=` and the request's JSON, base64url. */
  private[everyui] def address(page: String, mode: String, options: String, request: BrowserPasskeyRequest,
                               words: String => String): String = {
    val said = List("signIn", "create", "body", "continue", "retry", "failed").map(k =>
      PushJson.quote(k) + ":" + PushJson.quote(words("passkey.browser." + k))) :+
      (PushJson.quote("cancel") + ":" + PushJson.quote(Words.cancel))
    val json = "{\"v\":1,\"mode\":" + PushJson.quote(mode) + ",\"state\":" + PushJson.quote(request.state) +
      ",\"return\":" + PushJson.quote(request.returnTo) + ",\"options\":" + PushJson.quote(options) +
      ",\"words\":{" + said.mkString(",") + "}}"
    val base = page.takeWhile(_ != '#')
    base + "#everyui=" + base64url(json.getBytes(UTF_8))
  }

  /** How long a request waits: the options' timeout (milliseconds) and a minute for the person to reach the browser,
    * else five minutes; ten at most. */
  private def seconds(options: String): Double = waitFor.getOrElse {
    val parsed = PushJson.parse(options) match {
      case Some(m: Map[?, ?]) => m.asInstanceOf[Map[String, Any]].get("publicKey") match {
        case Some(inner: Map[?, ?]) => inner.asInstanceOf[Map[String, Any]]
        case _ => m.asInstanceOf[Map[String, Any]]
      }
      case _ => Map.empty[String, Any]
    }
    parsed.get("timeout").collect { case d: Double => d / 1000.0 + 60.0 }.map(s => math.min(s, 600.0)).getOrElse(300.0)
  }

  def base64url(bytes: Array[Byte]): String = java.util.Base64.getUrlEncoder.withoutPadding.encodeToString(bytes)

  /** The request waiting ended as if its time had run out: for specs. */
  private[everyui] def cancelWaiting(): Unit = waiting.foreach(_.cancel())
}
