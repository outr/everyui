package everyui.qt

import everyui.component.WebView
import everyui.render.Platform
import everyui.ui

import java.net.{InetAddress, ServerSocket}
import java.nio.charset.StandardCharsets.UTF_8

/** `--demo=webauth` (the Qt example only): a WebView's page asks for a security key (`navigator.credentials.get`, on
  * http://localhost, a secure context, its own relying party), and Qt WebEngine's request is put to the person in
  * EveryUI's dialog (`QtWebAuth`), to try by hand with a key: Qt WebEngine makes no request without one. The page is
  * served from a port of the demo's own on the loopback; `--mode=create` makes a passkey instead, `--timeout=` its
  * WebAuthn timeout (ms). Logs `webauth page <what the page said>` (loaded, answered, or its error's name) and
  * `webauth none` where the build has no web view; the dialog logs its own state (`webauth touch localhost`). */
object WebAuthDemo {
  private def page(create: Boolean, timeout: String): String = {
    val ask = if (create)
      "navigator.credentials.create({publicKey: {challenge: new Uint8Array(32), rp: {name: 'EveryUI', id: 'localhost'}, " +
        "user: {id: new Uint8Array(16), name: 'ada', displayName: 'Ada'}, pubKeyCredParams: [{type: 'public-key', alg: -7}], " +
        "authenticatorSelection: {authenticatorAttachment: 'cross-platform'}, timeout: " + timeout + "}})"
    else
      "navigator.credentials.get({publicKey: {challenge: new Uint8Array(32), rpId: 'localhost', timeout: " + timeout + ", " +
        "userVerification: 'discouraged', allowCredentials: [{type: 'public-key', id: new Uint8Array(16), transports: ['usb']}]}})"
    "<!doctype html><meta charset=\"utf-8\"><title>webauth</title><body style=\"background:#fff\"><p>asking</p><script>" +
      "webauth.postMessage('loaded');" + ask +
      ".then(function () { webauth.postMessage('answered'); }, function (e) { webauth.postMessage('error ' + e.name); });" +
      "</script></body>"
  }

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#808080")
    val view = new WebView("webauth")
    view.position.left @= 20.0
    view.position.top @= 20.0
    view.size.width := ui.size.width() - 40.0
    view.size.height := ui.size.height() - 40.0
    ui.children += view
    view.hear(said => Platform.log("webauth page " + said))
    if (!Platform.webViews()) Platform.log("webauth none")
    else {
      val body = page(Host.args.get("mode").contains("create"), Host.args.getOrElse("timeout", "120000")).getBytes(UTF_8)
      val server = new ServerSocket(0, 8, InetAddress.getLoopbackAddress)
      val serving = new Thread(() => {
        while (!server.isClosed) try {
          val s = server.accept()
          try {
            val in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream, UTF_8))
            var line = in.readLine()
            while (line != null && line.nonEmpty) line = in.readLine()
            val out = s.getOutputStream
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + body.length.toString +
              "\r\nConnection: close\r\n\r\n").getBytes(UTF_8))
            out.write(body)
            out.flush()
          } finally s.close()
        } catch { case _: java.io.IOException => () }
      }, "webauth-demo")
      serving.setDaemon(true)
      serving.start()
      view.source @= "http://localhost:" + server.getLocalPort.toString + "/"
      Platform.log("webauth up")
    }
  }
}
