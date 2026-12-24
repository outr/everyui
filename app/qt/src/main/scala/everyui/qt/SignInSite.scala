package everyui.qt

import everyui.render.Platform

import java.net.{InetAddress, ServerSocket, Socket}
import java.nio.charset.StandardCharsets.UTF_8

/** The site `SignInDemo` signs in to, served from a port of its own on the loopback: `/` and `/page`, a form
  * (`POST /enter`, which sends the browser on to `/done?code=entered`, as a sign-in does) and links; `/two`, another page;
  * `/hop`, sent on to `/page`, and `/start`, sent on to `/done?code=start` at once; `/window` and `/window-two`, each one
  * link in a new window (to `/done`, to `/two`); `/outside`, one link for another program; `/set?who=<name>`, which keeps the name in a cookie and in storage, and
  * `/look`; and `/done`, where the code should never come. Each request is logged as it comes, before it is answered
  * (`signin site GET /page`; its codes are made up), and every page says where it is and what cookies it has. */
final class SignInSite {
  private val server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

  /** Where it answers, with no slash after it. */
  val base: String = "http://127.0.0.1:" + server.getLocalPort.toString

  private val serving = new Thread(() => {
    while (!server.isClosed) try {
      val s = server.accept()
      val answering = new Thread(() => answer(s), "signin-answer")
      answering.setDaemon(true)
      answering.start()
    } catch { case _: java.io.IOException => () }
  }, "signin-site")
  serving.setDaemon(true)
  serving.start()

  // one request read whole (a form's words with it) and answered
  private def answer(s: Socket): Unit = try {
    s.setSoTimeout(30000)
    val in = s.getInputStream
    val head = new StringBuilder
    while (!head.toString.endsWith("\r\n\r\n")) {
      val b = in.read()
      if (b < 0) throw new java.io.IOException("closed")
      head.append(b.toChar)
    }
    val lines = head.toString.linesIterator.toList
    var left = lines.find(_.toLowerCase.startsWith("content-length:")).flatMap(_.drop(15).trim.toIntOption).getOrElse(0)
    while (left > 0 && in.read() >= 0) left -= 1
    val asked = lines.headOption.getOrElse("").split(' ')
    val at = asked.lift(1).getOrElse("/")
    Platform.log("signin site " + asked.headOption.getOrElse("") + " " + at)
    val out = s.getOutputStream
    out.write(SignInSite.answer(at))
    out.flush()
  } catch { case _: java.io.IOException => () } finally s.close()
}

object SignInSite {
  private def bytes(status: String, headers: List[String], body: String): Array[Byte] = {
    val held = body.getBytes(UTF_8)
    val lines = ("HTTP/1.1 " + status) :: "Content-Type: text/html; charset=utf-8" :: "Cache-Control: no-store" ::
      ("Content-Length: " + held.length.toString) :: "Connection: close" :: headers
    (lines.mkString("\r\n") + "\r\n\r\n").getBytes(UTF_8) ++ held
  }

  private def page(title: String, body: String): String =
    "<!doctype html><html><head><meta charset=\"utf-8\"><title>" + title + "</title><style>body{font:18px sans-serif;" +
      "margin:40px;background:#fff;color:#223}a,button{display:block;margin:16px 0;font:inherit}a.all{position:fixed;" +
      "inset:0;margin:0;background:#dde8ff}</style></head><body><h1>" + title + "</h1>" + body +
      "<script>function say() { signin.postMessage('at ' + location.pathname + ' cookie ' + (document.cookie || 'none') + " +
      "' kept ' + (localStorage.getItem('who') || 'none')); } say();</script></body></html>"

  private def moved(to: String, headers: String*): Array[Byte] = bytes("302 Found", ("Location: " + to) :: headers.toList, "")

  /** What is answered at `at`, a request's path with its query. */
  def answer(at: String): Array[Byte] = at.takeWhile(_ != '?') match {
    case "/" | "/page" => bytes("200 OK", Nil, page("Sign in", "<form id=\"form\" method=\"post\" action=\"/enter\">" +
      "<input name=\"name\" value=\"ada\"> <button>Sign in</button></form><a id=\"link\" href=\"/two\">Another page</a>" +
      "<a id=\"done\" href=\"/done?code=link\">Straight to the end</a>" +
      "<a id=\"own\" href=\"everyui-demo://done?code=own\">To an address of the app's own</a>" +
      "<a id=\"other\" href=\"everyui-other://open\">To another program</a>"))
    case "/outside" => bytes("200 OK", Nil, page("Outside", "<a class=\"all\" href=\"everyui-other://open\">Another program</a>"))
    case "/two" => bytes("200 OK", Nil, page("Another page", "<a href=\"/page\">Back to the sign-in</a>"))
    case "/enter" => moved("/done?code=entered", "Set-Cookie: session=entered; Path=/")
    case "/hop" => moved("/page")
    case "/start" => moved("/done?code=start")
    case "/window" => bytes("200 OK", Nil, page("A window", "<a class=\"all\" target=\"_blank\" href=\"/done?code=window\">End</a>"))
    case "/window-two" => bytes("200 OK", Nil, page("A window", "<a class=\"all\" target=\"_blank\" href=\"/two\">Another</a>"))
    case "/set" =>
      val who = at.dropWhile(_ != '=').drop(1)
      bytes("200 OK", List("Set-Cookie: who=" + who + "; Path=/; Max-Age=86400"),
        page("Kept", "<script>localStorage.setItem('who', '" + who + "')</script>"))
    case "/look" => bytes("200 OK", Nil, page("Looked", ""))
    case "/done" => bytes("200 OK", Nil, page("The site was sent the code", ""))
    case _ => bytes("404 Not Found", Nil, "")
  }
}
