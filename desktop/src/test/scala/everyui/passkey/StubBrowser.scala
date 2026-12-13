package everyui.passkey

import everyui.push.PushJson

import java.io.{BufferedReader, InputStreamReader}
import java.net.Socket
import java.nio.charset.StandardCharsets.UTF_8

/** The person's browser as a spec stands it in (`BrowserPasskeys.opener`): no browser is opened. It keeps each address
  * the app opened, reads the request from its fragment as the passkey page does, and answers the loopback as the page
  * would (or as an attacker might), over a plain socket: a credential, a cancel, an error, another state. */
class StubBrowser {
  @volatile var opened: Vector[String] = Vector.empty

  /** What the app hands `BrowserPasskeys.opener`. */
  val open: String => Unit = url => synchronized { opened = opened :+ url }

  /** The request in the last address opened, as the page reads it. */
  def request: Map[String, Any] = StubBrowser.request(opened.last)
}

object StubBrowser {
  /** The request in `url`'s fragment (`#everyui=` and its JSON, base64url). */
  def request(url: String): Map[String, Any] = {
    val fragment = url.dropWhile(_ != '#').drop(1)
    val encoded = fragment.split('&').find(_.startsWith("everyui=")).map(_.drop(8)).getOrElse("")
    val json = new String(java.util.Base64.getUrlDecoder.decode(encoded), UTF_8)
    PushJson.parse(json) match {
      case Some(m: Map[?, ?]) => m.asInstanceOf[Map[String, Any]]
      case _ => Map.empty
    }
  }

  /** A GET of `path` (and its query) at `returnTo`'s host and port, as a browser sends one: its status (0 where nothing
    * answered: the port closed) and its body. */
  def get(returnTo: String, target: String): (Int, String) =
    send(returnTo, hostPort => "GET " + target + " HTTP/1.1\r\nHost: " + hostPort +
      "\r\nUser-Agent: stub\r\nAccept: text/html\r\nConnection: close\r\n\r\n")

  /** A form posted to the answer's path at `returnTo`, as the page posts a credential with its PRF's results: `form`
    * its body (`application/x-www-form-urlencoded`). Its status and body as `get`'s. */
  def post(returnTo: String, form: String): (Int, String) =
    send(returnTo, hostPort => "POST " + BrowserPasskeys.Answer + " HTTP/1.1\r\nHost: " + hostPort +
      "\r\nUser-Agent: stub\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: " +
      form.getBytes(UTF_8).length.toString + "\r\nConnection: close\r\n\r\n" + form)

  // `request` (given the host and port) sent to `returnTo`'s port: the status and body answered
  private def send(returnTo: String, request: String => String): (Int, String) = {
    val hostPort = returnTo.stripPrefix("http://").takeWhile(_ != '/')
    val port = hostPort.dropWhile(_ != ':').drop(1).toInt
    try {
      val socket = new Socket("127.0.0.1", port)
      try {
        socket.setSoTimeout(10000)
        val out = socket.getOutputStream
        out.write(request(hostPort).getBytes(UTF_8))
        out.flush()
        val in = new BufferedReader(new InputStreamReader(socket.getInputStream, UTF_8))
        val status = Option(in.readLine()).flatMap(_.split(" ").lift(1)).flatMap(_.toIntOption).getOrElse(0)
        var line = in.readLine()
        while (line != null && line.nonEmpty) line = in.readLine()
        val body = new StringBuilder
        line = in.readLine()
        while (line != null) {
          body.append(line).append('\n')
          line = in.readLine()
        }
        (status, body.toString)
      } finally socket.close()
    } catch { case _: java.io.IOException => (0, "") }
  }

  /** The page's answer: `what` ("credential=...", "cancelled=1", "error=...") with `state`, to the request's path. */
  def answer(returnTo: String, state: String, what: String): (Int, String) =
    get(returnTo, BrowserPasskeys.Answer + "?state=" + java.net.URLEncoder.encode(state, "UTF-8") + "&" + what)

  /** A credential's JSON as the page sends it. */
  def credential(json: String): String = "credential=" + BrowserPasskeys.base64url(json.getBytes(UTF_8))

  /** The form the page posts a credential with its PRF's results in, with `state`. */
  def form(state: String, json: String): String =
    "state=" + java.net.URLEncoder.encode(state, "UTF-8") + "&" + credential(json)
}
