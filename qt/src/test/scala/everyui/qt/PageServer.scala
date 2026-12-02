package everyui.qt

import java.io.File
import java.net.{InetAddress, ServerSocket, Socket}
import java.util.concurrent.TimeUnit

/** Pages a spec serves itself, on this machine alone (127.0.0.1), so a page from the network is one of its own: over
  * `http:` by a server of the spec's own (a socket by hand, as Scala Native has no HTTP server), and over `https:` by
  * OpenSSL's (`openssl s_server -WWW`) with a certificate made for the run, which the app's engine is told to take
  * (`trustingHome`, for the spec's app alone). Each file of `dir` is served at its name. */
final class PageServer(dir: File) {
  private val socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
  @volatile private var open = true

  /** Where the `http:` server answers: `http://127.0.0.1:<port>/`. */
  val http: String = "http://127.0.0.1:" + socket.getLocalPort + "/"

  private val serving = new Thread(() => {
    while (open) {
      try {
        val s = socket.accept()
        val t = new Thread(() => answer(s))
        t.setDaemon(true)
        t.start()
      } catch { case _: Throwable => () }
    }
  })
  serving.setDaemon(true)
  serving.start()

  private lazy val tls: (Process, Int) = {
    val key = new File(dir, "spec-key.pem")
    val cert = new File(dir, "spec-cert.pem")
    val made = new ProcessBuilder("openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1", "-subj",
      "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1", "-keyout", key.getAbsolutePath, "-out",
      cert.getAbsolutePath)
      .redirectErrorStream(true).redirectOutput(new File(dir, "openssl-req.log")).start()
    made.waitFor(60L, TimeUnit.SECONDS)
    val port = { val free = new ServerSocket(0); try free.getLocalPort finally free.close() }
    val server = new ProcessBuilder("openssl", "s_server", "-quiet", "-accept", port.toString, "-cert",
      cert.getAbsolutePath, "-key", key.getAbsolutePath, "-WWW").directory(dir)
      .redirectErrorStream(true).redirectOutput(new File(dir, "openssl-server.log")).start()
    // (and stopped as the specs' process ends, whatever ends it)
    Runtime.getRuntime.addShutdownHook(new Thread(() => { server.destroyForcibly(); () }))
    // (listening once it takes a connection)
    val until = System.nanoTime() + 20000000000L
    var up = false
    while (!up && System.nanoTime() < until) {
      up = try { new Socket("127.0.0.1", port).close(); true } catch { case _: Throwable => false }
      if (!up) Thread.sleep(100L)
    }
    (server, port)
  }

  /** Where the `https:` server answers: `https://127.0.0.1:<port>/`. */
  def https: String = "https://127.0.0.1:" + tls._2 + "/"

  /** A home whose NSS database (`.pki/nssdb`, where Chromium on Linux, Qt WebEngine's among them, looks for the
    * authorities it trusts) trusts the run's certificate, for an app run with it as its HOME: what the spec's app alone
    * trusts, made for the run. */
  def trustingHome(home: File): File = {
    tls
    val db = new File(home, ".pki/nssdb")
    db.mkdirs()
    def certutil(args: String*): Unit = new ProcessBuilder(("certutil" +: args)*).redirectErrorStream(true)
      .redirectOutput(new File(dir, "certutil.log")).start().waitFor(60L, TimeUnit.SECONDS)
    if (!new File(db, "cert9.db").isFile) certutil("-N", "-d", "sql:" + db.getAbsolutePath, "--empty-password")
    certutil("-A", "-d", "sql:" + db.getAbsolutePath, "-n", "everyui-spec", "-t", "C,,", "-i",
      new File(dir, "spec-cert.pem").getAbsolutePath)
    home
  }

  // one request answered, its path read from the first line: the file of that name, or 404
  private def answer(s: Socket): Unit = try {
    s.setSoTimeout(10000)
    val in = s.getInputStream
    val head = new StringBuilder
    while (!head.toString.endsWith("\r\n\r\n")) {
      val b = in.read()
      if (b < 0) throw new IllegalStateException("closed")
      head.append(b.toChar)
    }
    val path = head.toString.linesIterator.next().split(' ').lift(1).getOrElse("/").takeWhile(c => c != '?' && c != '#')
    val file = new File(dir, path.stripPrefix("/"))
    val out = s.getOutputStream
    if (path.contains("..") || !file.isFile) out.write("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes("US-ASCII"))
    else {
      val bytes = java.nio.file.Files.readAllBytes(file.toPath)
      out.write(("HTTP/1.0 200 OK\r\nContent-Type: " + PageServer.mime(file.getName) + "\r\nContent-Length: " +
        bytes.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"))
      out.write(bytes)
    }
    out.flush()
  } catch { case _: Throwable => () } finally s.close()

  def close(): Unit = {
    open = false
    socket.close()
    if (tlsStarted) {
      tls._1.destroy()
      if (!tls._1.waitFor(10L, TimeUnit.SECONDS)) tls._1.destroyForcibly()
    }
  }

  private def tlsStarted: Boolean = new File(dir, "openssl-server.log").exists
}

object PageServer {
  def mime(name: String): String = name.substring(name.lastIndexOf('.') + 1).toLowerCase match {
    case "html" => "text/html; charset=utf-8"
    case "js" => "text/javascript"
    case "webm" => "video/webm"
    case "mp4" => "video/mp4"
    case _ => "application/octet-stream"
  }
}
