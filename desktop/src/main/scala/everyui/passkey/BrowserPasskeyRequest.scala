package everyui.passkey

import everyui.render.Platform

import java.io.{BufferedReader, InputStreamReader}
import java.net.{InetAddress, ServerSocket, Socket, SocketTimeoutException, URLDecoder}
import java.nio.charset.StandardCharsets.UTF_8

/** One passkey request handed to the browser (`BrowserPasskeys`): the loopback port it is answered on, taken for it
  * alone, and its state, 128 random bits the page sends back. A thread of its own listens until the answer with its
  * state comes (the port let go at once, so that answer again is refused), `seconds` pass, or it is cancelled; an
  * answer with another state is refused and the wait goes on. `finished` hears how it ended, once, on the thread that
  * draws, and whether the browser said so. `words` are the app's, for the page the browser is answered with. */
final class BrowserPasskeyRequest(seconds: Double, words: String => String,
                                  finished: (PasskeyResult, Boolean) => Unit) {
  private val server = new ServerSocket(0, 8, InetAddress.getLoopbackAddress)

  /** The state the answer must carry. */
  val state: String = {
    val bytes = new Array[Byte](16)
    BrowserPasskeyRequest.random.nextBytes(bytes)
    BrowserPasskeys.base64url(bytes)
  }

  /** Where the page answers. */
  val returnTo: String = "http://127.0.0.1:" + server.getLocalPort.toString + BrowserPasskeys.Answer

  // the pages the browser is answered with, in the app's words, made here on the thread that draws
  private val donePage = BrowserPasskeyRequest.page(words("passkey.browser.done"))
  private val cancelledPage = BrowserPasskeyRequest.page(words("passkey.browser.cancelled"))
  private val expiredPage = BrowserPasskeyRequest.page(words("passkey.browser.expired"))

  @volatile private var ended = false

  /** Whether it has ended. */
  def answered: Boolean = ended

  private val listening = new Thread(() => listen(), "everyui-passkey")
  listening.setDaemon(true)
  listening.start()

  /** Ended as cancelled (another request took its place, or a spec's): the browser's answer after it finds no one. */
  def cancel(): Unit = end(PasskeyResult.PasskeyCancelled, browser = false)

  /** Ended as failed, with `message`. */
  def fail(message: String): Unit = end(PasskeyResult.PasskeyFailed(message), browser = false)

  // once, on the thread that draws: the port let go, and `finished` told
  private def end(result: PasskeyResult, browser: Boolean): Unit = {
    val first = synchronized {
      val was = ended
      ended = true
      !was
    }
    if (first) {
      close()
      finished(result, browser)
    }
  }

  private def close(): Unit = try server.close() catch { case _: Throwable => () }

  // answers until the one with this request's state, the time running out, or the port closed
  private def listen(): Unit = {
    val until = System.currentTimeMillis() + (seconds * 1000.0).toLong
    var result: Option[PasskeyResult] = None
    while (result.isEmpty && !ended && !server.isClosed && System.currentTimeMillis() < until) {
      try {
        server.setSoTimeout(math.max(1L, until - System.currentTimeMillis()).min(Int.MaxValue.toLong).toInt)
        val socket = server.accept()
        try result = answer(socket)
        finally socket.close()
      }
      catch {
        case _: SocketTimeoutException => ()
        case _: java.io.IOException => ()
        // one request it could not read goes unanswered: the wait goes on for its own
        case t: Exception => Platform.log("passkey: a request on the loopback was not read: " + t.toString)
      }
    }
    // the port let go here, at once, so the same answer again is refused
    close()
    val ending = result.getOrElse(PasskeyResult.PasskeyCancelled)
    val fromBrowser = result.nonEmpty
    Platform.later(() => end(ending, fromBrowser))
  }

  // one request on the loopback answered: the result where it is this request's answer
  private def answer(socket: Socket): Option[PasskeyResult] = {
    socket.setSoTimeout(5000)
    val in = new BufferedReader(new InputStreamReader(socket.getInputStream, UTF_8))
    val line = Option(in.readLine()).getOrElse("")
    // the headers read through, only the length of a form's body kept
    var length = 0
    var header = in.readLine()
    while (header != null && header.nonEmpty) {
      val colon = header.indexOf(':')
      if (colon > 0 && header.substring(0, colon).trim.equalsIgnoreCase("Content-Length"))
        length = header.substring(colon + 1).trim.toIntOption.getOrElse(0)
      header = in.readLine()
    }
    val words = line.split(" ")
    val method = words.headOption.getOrElse("")
    val target = words.lift(1).getOrElse("")
    val path = target.takeWhile(_ != '?')
    // a credential with its PRF's results comes in a form's body (never an address, which the browser keeps in its
    // history); everything else in the address's query
    val query =
      if (method == "POST") BrowserPasskeyRequest.query(BrowserPasskeyRequest.body(in, length))
      else BrowserPasskeyRequest.query(target.dropWhile(_ != '?').drop(1))
    val (status, body, result) =
      if (path != BrowserPasskeys.Answer) ("404 Not Found", "", None)
      else if (method != "GET" && method != "POST") ("405 Method Not Allowed", "", None)
      else if (!query.get("state").exists(s => BrowserPasskeyRequest.same(s, state))) ("400 Bad Request", expiredPage, None)
      else BrowserPasskeyRequest.result(query) match {
        case None => ("400 Bad Request", expiredPage, None)
        case Some(r @ PasskeyResult.Credential(_)) => ("200 OK", donePage, Some(r))
        case Some(r) => ("200 OK", cancelledPage, Some(r))
      }
    val bytes = body.getBytes(UTF_8)
    val out = socket.getOutputStream
    out.write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " +
      bytes.length.toString + "\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
      "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n\r\n").getBytes(UTF_8))
    // (no empty write: Scala Native's socket reads the first byte of what it is given)
    if (bytes.nonEmpty) out.write(bytes)
    out.flush()
    result
  }
}

object BrowserPasskeyRequest {
  private lazy val random = new java.security.SecureRandom()

  /** A query's names to their values, decoded. */
  def query(text: String): Map[String, String] = text.split('&').toList.filter(_.nonEmpty).map { pair =>
    val cut = pair.indexOf('=')
    val (k, v) = if (cut < 0) (pair, "") else (pair.substring(0, cut), pair.substring(cut + 1))
    def decode(s: String): String = if (s.isEmpty) s else try URLDecoder.decode(s, "UTF-8") catch { case _: Exception => s }
    decode(k) -> decode(v)
  }.toMap

  /** The most of a form's body read: a credential's JSON is a few kilobytes. */
  val MaxBody: Int = 256 * 1024

  /** A form's body (`application/x-www-form-urlencoded`, all ASCII, so its characters are its bytes): `length` of
    * them, at most MaxBody, or as many as came before the browser stopped. */
  def body(in: java.io.Reader, length: Int): String = {
    val wanted = math.min(math.max(length, 0), MaxBody)
    val chars = new Array[Char](wanted)
    var got = 0
    var more = true
    while (more && got < wanted) {
      val n = in.read(chars, got, wanted - got)
      if (n < 0) more = false else got += n
    }
    new String(chars, 0, got)
  }

  /** The same state, compared in a time that says nothing of where they differ. */
  def same(a: String, b: String): Boolean = a.nonEmpty && b.nonEmpty && {
    val (x, y) = (a.getBytes(UTF_8), b.getBytes(UTF_8))
    var differ = x.length ^ y.length
    var i = 0
    while (i < math.min(x.length, y.length)) {
      differ |= x(i) ^ y(i)
      i += 1
    }
    differ == 0
  }

  /** What the page's answer says: `credential` (the credential's JSON, base64url), `cancelled`, or `error` (the
    * browser's error's name and message; NotAllowedError, the person closing it or its time running out, as
    * cancelled); None where it says none of them. */
  def result(query: Map[String, String]): Option[PasskeyResult] =
    query.get("credential").map { c =>
      val json = try new String(java.util.Base64.getUrlDecoder.decode(c.trim.replace('+', '-').replace('/', '_')), UTF_8)
        catch { case _: Exception => "" }
      if (json.trim.startsWith("{")) PasskeyResult.Credential(json) else PasskeyResult.PasskeyFailed("an answer that is not a credential")
    }.orElse(query.get("cancelled").map(_ => PasskeyResult.PasskeyCancelled))
      .orElse(query.get("error").map { e =>
        if (e.startsWith("NotAllowedError") || e.startsWith("AbortError")) PasskeyResult.PasskeyCancelled
        else PasskeyResult.PasskeyFailed(e)
      })

  /** A page saying `words`, that closes itself where the browser lets it. */
  def page(words: String): String = {
    val said = words.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
      "<title>" + said + "</title><body style=\"font-family:system-ui,sans-serif;max-width:32em;margin:4em auto;" +
      "padding:0 1em;line-height:1.5\"><p>" + said + "</p></body>"
  }
}
