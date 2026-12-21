package everyui.qt

import java.io.{BufferedReader, File, InputStream, InputStreamReader, OutputStream}
import java.net.Socket
import java.util.concurrent.TimeUnit

/** A page in a headless Chrome of the spec's own, driven over its DevTools protocol with nothing between (a socket,
  * HTTP and a WebSocket by hand, so the same code runs on both editions: Scala Native has no java.net.http): the
  * reference a guest of Qt WebEngine is held to, what Chrome on the same machine does with the same page. Muted, its
  * profile a directory of its own under `dir`, removed with it; no network beyond the page's own files. */
final class ChromePage private (process: Process, profile: File, socket: Socket) {
  private val in: InputStream = socket.getInputStream
  private val out: OutputStream = socket.getOutputStream
  private var ids = 0

  /** `expression` evaluated in the page, as a string (`String(...)` of what it gives; a promise awaited). */
  def eval(expression: String): String = {
    val reply = call("Runtime.evaluate", "{\"expression\":" + ChromePage.quote("String(" + expression + ")") +
      ",\"awaitPromise\":true,\"returnByValue\":true}")
    ChromePage.stringValue(reply).getOrElse(throw new IllegalStateException("no value for " + expression + ": " + reply))
  }

  // Chrome and its own processes (its renderer, its GPU process), whose share of the CPU a wait on the page counts by
  private def own: Seq[Long] = Seq(process.pid())

  /** `expression` evaluated until it is "true", every 100 ms, for `seconds` of waiting counted as Chrome was given the
    * CPU (`Progress`): whether it came true. */
  def until(expression: String, seconds: Double = 30.0): Boolean =
    Progress.until(own, seconds)(eval(expression) == "true")

  /** `expression` evaluated every 100 ms until what it gives has changed from `from` and then stayed as it is for
    * `quiet` seconds (counted as `until` counts), for `seconds` at most: what it gave last. A page's reading once what
    * moves it (a wheel's turn, a scroll's animation) has finished, however long the machine took to finish it. */
  def settled(expression: String, from: String, quiet: Double = 1.0, seconds: Double = 30.0): String =
    Progress.settled(own, from, quiet, seconds)(eval(expression))

  /** `seconds` of waiting counted as `until` counts: a settling time of work Chrome was given, not of the clock. */
  def pause(seconds: Double): Unit = Progress.sleep(own, seconds)

  /** A mouse wheel's turn at the page's point `x`, `y` (CSS pixels), `dy` pixels down, as Chrome hands its own. */
  def wheel(x: Double, y: Double, dy: Double): Unit =
    call("Input.dispatchMouseEvent", "{\"type\":\"mouseWheel\",\"x\":" + x + ",\"y\":" + y +
      ",\"deltaX\":0,\"deltaY\":" + dy + "}")

  // Chrome ended as the spec's process ends however it ends short of SIGKILL (a failure that skipped a `close`, a
  // timeout's SIGTERM)
  private val ending: Thread = {
    val t = new Thread(() => close(), "everyui-chrome-end")
    Runtime.getRuntime.addShutdownHook(t)
    t
  }

  def close(): Unit = {
    if (Thread.currentThread() ne ending)
      try Runtime.getRuntime.removeShutdownHook(ending) catch { case _: IllegalStateException => () }
    try socket.close() catch { case _: Throwable => () }
    process.destroy()
    if (!process.waitFor(10L, TimeUnit.SECONDS)) process.destroyForcibly()
    // (its watcher let go: `ChromePage.watched`)
    try process.getOutputStream.close() catch { case _: Throwable => () }
    ChromePage.removeAll(profile)
  }

  private def call(method: String, params: String): String = {
    ids += 1
    val id = ids
    send("{\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params + "}")
    var reply = ""
    while (!reply.startsWith("{\"id\":" + id + ",")) reply = receive()
    if (reply.contains("\"error\":")) throw new IllegalStateException(method + ": " + reply)
    reply
  }

  // a text frame, masked as a client's must be
  private def send(text: String): Unit = {
    val bytes = text.getBytes("UTF-8")
    val head = new java.io.ByteArrayOutputStream()
    head.write(0x81)
    if (bytes.length < 126) head.write(0x80 | bytes.length)
    else {
      head.write(0x80 | 126)
      head.write((bytes.length >> 8) & 0xff)
      head.write(bytes.length & 0xff)
    }
    val mask = Array[Byte](0x12, 0x34, 0x56, 0x78)
    head.write(mask)
    out.write(head.toByteArray)
    out.write(bytes.indices.map(i => (bytes(i) ^ mask(i % 4)).toByte).toArray)
    out.flush()
  }

  // a message, its fragments joined (control frames passed over)
  private def receive(): String = {
    val message = new java.io.ByteArrayOutputStream()
    var done = false
    while (!done) {
      val first = read()
      val second = read()
      var length = (second & 0x7f).toLong
      if (length == 126) length = (read().toLong << 8) | read()
      else if (length == 127) length = (0 until 8).foldLeft(0L)((n, _) => (n << 8) | read())
      val payload = new Array[Byte](length.toInt)
      var at = 0
      while (at < payload.length) {
        val n = in.read(payload, at, payload.length - at)
        if (n < 0) throw new IllegalStateException("Chrome closed its socket")
        at += n
      }
      val opcode = first & 0x0f
      if (opcode == 0 || opcode == 1) {
        message.write(payload)
        done = (first & 0x80) != 0
      } else if (opcode == 8) throw new IllegalStateException("Chrome closed its socket")
    }
    new String(message.toByteArray, "UTF-8")
  }

  private def read(): Int = {
    val b = in.read()
    if (b < 0) throw new IllegalStateException("Chrome closed its socket")
    b
  }
}

object ChromePage {
  /** The Chrome this machine has (Chromium, or Google's), if any. */
  lazy val binary: Option[String] = List("chromium", "google-chrome-stable", "google-chrome").flatMap { name =>
    Option(System.getenv("PATH")).toList.flatMap(_.split(':')).map(d => new File(d, name)).find(_.canExecute)
  }.headOption.map(_.getAbsolutePath)

  /** `url` open in a headless Chrome `width` by `height` CSS pixels, at `scale` device pixels to one, once its page has
    * loaded. */
  def open(url: String, width: Int, height: Int, scale: Double, dir: File): ChromePage = {
    val chrome = binary.getOrElse(throw new IllegalStateException("no Chrome on this machine"))
    dir.mkdirs()
    val profile = java.nio.file.Files.createTempDirectory(dir.toPath, "chrome-profile").toFile
    val pb = new ProcessBuilder((watched(profile.getAbsolutePath) ++ Seq(chrome, "--headless", "--mute-audio", "--no-first-run", "--no-default-browser-check",
      "--disable-extensions", "--disable-background-networking", "--remote-debugging-port=0",
      "--user-data-dir=" + profile.getAbsolutePath, "--window-size=" + width + "," + height,
      "--force-device-scale-factor=" + scale, "--allow-file-access-from-files", url))*)
    pb.environment().remove("DBUS_SESSION_BUS_ADDRESS")
    pb.redirectOutput(new File(dir, "chrome-out.log"))
    val process = pb.start()
    try {
      // "DevTools listening on ws://127.0.0.1:<port>/devtools/browser/<id>"
      val err = new BufferedReader(new InputStreamReader(process.getErrorStream, "UTF-8"))
      var line = err.readLine()
      while (line != null && !line.contains("DevTools listening on ")) line = err.readLine()
      if (line == null) throw new IllegalStateException("Chrome said no DevTools port")
      val drain = new Thread(() => try { while (err.readLine() != null) () } catch { case _: Throwable => () })
      drain.setDaemon(true)
      drain.start()
      val port = line.split("ws://127.0.0.1:").last.takeWhile(_.isDigit).toInt
      val path = pagePath(port, process.pid())
      val socket = new Socket("127.0.0.1", port)
      socket.setSoTimeout(60000)
      handshake(socket, port, path)
      val page = new ChromePage(process, profile, socket)
      if (!page.until("document.readyState === 'complete'")) throw new IllegalStateException("the page never loaded")
      page
    } catch {
      case t: Throwable =>
        process.destroyForcibly()
        try process.getOutputStream.close() catch { case _: Throwable => () }
        removeAll(profile)
        throw t
    }
  }

  // the page's own endpoint, from the list Chrome serves (asked until the page is in it)
  private def pagePath(port: Int, pid: Long): String = {
    var found: Option[String] = None
    Progress.until(Seq(pid), 30.0) {
      val body = try get(port, "/json/list") catch { case _: Throwable => "" }
      found = "\"type\":\\s*\"page\"[^}]*?\"webSocketDebuggerUrl\":\\s*\"ws://[^/]+(/[^\"]+)\"".r.findFirstMatchIn(body)
        .map(_.group(1)).orElse("\"webSocketDebuggerUrl\":\\s*\"ws://[^/]+(/devtools/page/[^\"]+)\"".r
          .findFirstMatchIn(body).map(_.group(1)))
      found.nonEmpty
    }
    found.getOrElse(throw new IllegalStateException("Chrome listed no page"))
  }

  private def get(port: Int, path: String): String = {
    val s = new Socket("127.0.0.1", port)
    try {
      s.getOutputStream.write(("GET " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nConnection: close\r\n\r\n")
        .getBytes("US-ASCII"))
      s.getOutputStream.flush()
      // (its length, read to the end of its body: Chrome keeps the connection open whatever it is asked)
      s.setSoTimeout(10000)
      val in = s.getInputStream
      val head = new StringBuilder
      while (!head.toString.endsWith("\r\n\r\n")) {
        val b = in.read()
        if (b < 0) throw new IllegalStateException("Chrome answered nothing")
        head.append(b.toChar)
      }
      val length = "(?i)content-length:\\s*(\\d+)".r.findFirstMatchIn(head.toString).map(_.group(1).toInt).getOrElse(0)
      val body = new Array[Byte](length)
      var at = 0
      while (at < length) {
        val n = in.read(body, at, length - at)
        if (n < 0) throw new IllegalStateException("Chrome closed its answer")
        at += n
      }
      new String(body, "UTF-8")
    } finally s.close()
  }

  private def handshake(socket: Socket, port: Int, path: String): Unit = {
    val out = socket.getOutputStream
    out.write(("GET " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nUpgrade: websocket\r\n" +
      "Connection: Upgrade\r\nSec-WebSocket-Key: ZXZlcnl1aS1zcGVjLWtleQ==\r\nSec-WebSocket-Version: 13\r\n\r\n")
      .getBytes("US-ASCII"))
    out.flush()
    // the answer's head, to its blank line
    val in = socket.getInputStream
    val head = new StringBuilder
    while (!head.toString.endsWith("\r\n\r\n")) {
      val b = in.read()
      if (b < 0) throw new IllegalStateException("Chrome refused the WebSocket")
      head.append(b.toChar)
    }
    if (!head.toString.startsWith("HTTP/1.1 101"))
      throw new IllegalStateException("Chrome refused the WebSocket: " + head)
  }

  /** `s` as a JSON string. */
  def quote(s: String): String = {
    val b = new StringBuilder("\"")
    s.foreach {
      case '"' => b.append("\\\"")
      case '\\' => b.append("\\\\")
      case '\n' => b.append("\\n")
      case '\r' => b.append("\\r")
      case '\t' => b.append("\\t")
      case c if c < ' ' => b.append("\\u%04x".format(c.toInt))
      case c => b.append(c)
    }
    b.append('"').toString
  }

  // the string a reply's result holds
  private def stringValue(reply: String): Option[String] =
    "\"result\":\\{\"result\":\\{\"type\":\"string\",\"value\":\"((?:[^\"\\\\]|\\\\.)*)\"".r.findFirstMatchIn(reply)
      .map(m => unquote(m.group(1)))

  private def unquote(s: String): String = {
    val b = new StringBuilder
    var i = 0
    while (i < s.length) {
      val c = s.charAt(i)
      if (c == '\\' && i + 1 < s.length) {
        s.charAt(i + 1) match {
          case 'n' => b.append('\n')
          case 't' => b.append('\t')
          case 'r' => b.append('\r')
          case 'u' if i + 5 < s.length =>
            b.append(Integer.parseInt(s.substring(i + 2, i + 6), 16).toChar)
            i += 4
          case other => b.append(other)
        }
        i += 2
      } else {
        b.append(c)
        i += 1
      }
    }
    b.toString
  }

  /** Chrome's command started through a shell that becomes it (`exec`: the process started is Chrome) and leaves a
    * watcher on the pipe of its standard input: once the pipe closes (`close`, or the kernel as the spec's process dies,
    * SIGKILL among it, where no hook runs) it stops Chrome where it is still there (its pid still a Chrome's) and removes
    * `profile`, so no failing spec leaves a Chrome running. As the build's QtXvfb.command keeps Xvfb from outliving its
    * starter. */
  def watched(profile: String): Seq[String] = Seq("sh", "-c",
    "exec 3<&0; (read -r _ <&3; case \"$(cat /proc/$$/comm 2>/dev/null)\" in chrom*|headless*) kill $$; sleep 3; " +
      "case \"$(cat /proc/$$/comm 2>/dev/null)\" in chrom*|headless*) kill -9 $$;; esac;; esac; rm -rf \"$0\") " +
      ">/dev/null 2>&1 </dev/null & exec \"$@\" </dev/null 3<&-", profile)

  private[qt] def removeAll(f: File): Unit = {
    Option(f.listFiles()).toList.flatten.foreach(removeAll)
    f.delete()
  }
}
