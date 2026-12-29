package everyui.qt

import java.io.File
import java.net.{InetAddress, ServerSocket, Socket}
import java.util.concurrent.TimeUnit

/** Pages a spec serves itself, on this machine alone (127.0.0.1), so a page from the network is one of its own: over
  * `http:` by a server of the spec's own (a socket by hand, as Scala Native has no HTTP server), and over `https:` by
  * OpenSSL's (`openssl s_server -WWW`) with a certificate made for the run, which the app's engine is told to take
  * (`trustingHome`, for the spec's app alone). Each file of `dir` is served at its name.
  *
  * Nothing of the `https:` server is taken as ready on the clock's word: the certificate is made and read back, the
  * server is ready once a TLS client trusting that certificate alone (`openssl s_client`, the run's certificate its
  * only authority) has been handed a page by it, so the port it took is its own and not another process's that came
  * between its choosing and its taking (another edition's server, made with a certificate of its own), and the home's
  * NSS database is ready once it lists the certificate as trusted. Each step's bound is waiting this process did, a
  * turn counting for no more than 350 ms (`PageServer.ran`, as QtOnDisplay and QtWalk count theirs), and a step that
  * does not come right throws, saying what its tool said, rather than leaving the app to load a page that is not there
  * yet. */
final class PageServer(dir: File) {
  private val socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
  @volatile private var open = true

  private val asked = scala.collection.mutable.HashMap.empty[String, Int]

  /** How many times the file `name` has been asked of the `http:` server. */
  def times(name: String): Int = asked.synchronized(asked.getOrElse("/" + name, 0))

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

  private val key = new File(dir, "spec-key.pem")
  /** The run's certificate, which the `https:` server presents and the app's home trusts. */
  val cert: File = new File(dir, "spec-cert.pem")
  /** What the `https:` server logs. */
  val tlsLog: File = new File(dir, "openssl-server.log")
  // the `https:` servers started (a port lost to another process starts another), for `close`; a log left by an earlier
  // run says nothing
  @volatile private var tlsServers = List.empty[Process]

  private lazy val tls: (Process, Int) = {
    key.delete()
    cert.delete()
    val made = PageServer.tool(new File(dir, "openssl-req.log"), 60, "openssl", "req", "-x509", "-newkey", "rsa:2048",
      "-nodes", "-days", "1", "-subj", "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1", "-keyout",
      key.getAbsolutePath, "-out", cert.getAbsolutePath)
    if (made != 0 || !PageServer.pem(cert) || !key.isFile)
      throw new IllegalStateException("openssl req made no certificate (" + PageServer.status(made) + "): " +
        PageServer.tail(new File(dir, "openssl-req.log"), 10))
    // a port taken by another process between its choosing and the server's taking it is chosen again
    var started: Option[(Process, Int)] = None
    var tries = 0
    val why = new StringBuilder
    while (started.isEmpty && tries < 5) {
      tries += 1
      val port = { val free = new ServerSocket(0); try free.getLocalPort finally free.close() }
      val server = new ProcessBuilder("openssl", "s_server", "-quiet", "-accept", port.toString, "-cert",
        cert.getAbsolutePath, "-key", key.getAbsolutePath, "-WWW").directory(dir)
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(tlsLog)).start()
      tlsServers = server :: tlsServers
      // (and stopped as the specs' process ends, whatever ends it)
      Runtime.getRuntime.addShutdownHook(new Thread(() => { server.destroyForcibly(); () }))
      val answered = PageServer.within(20.0, 40) {
        if (!server.isAlive) Some(false) else if (handsOver(port)) Some(true) else None
      }
      if (answered.contains(true)) started = Some((server, port))
      else {
        why.append("port " + port + ": " + (if (!server.isAlive) "the server ended (" + PageServer.status(server.exitValue())
          + ")" else "no page over TLS in 20 s of waiting") + "; ")
        PageServer.stop(server)
      }
    }
    started.getOrElse(throw new IllegalStateException("openssl s_server never served a page over TLS: " + why +
      PageServer.tail(tlsLog, 10)))
  }

  // whether a TLS client trusting the run's certificate alone, and checking it is for 127.0.0.1, is handed a page by the
  // server at `port`: the server up, and the port its own
  private def handsOver(port: Int): Boolean = {
    val log = new File(dir, "openssl-client.log")
    val pb = new ProcessBuilder("openssl", "s_client", "-quiet", "-connect", "127.0.0.1:" + port, "-CAfile",
      cert.getAbsolutePath, "-verify_return_error", "-verify_ip", "127.0.0.1")
      .redirectErrorStream(true).redirectOutput(log)
    val client = pb.start()
    try {
      val out = client.getOutputStream
      out.write("GET /probe.html HTTP/1.0\r\n\r\n".getBytes("US-ASCII"))
      out.flush()
      out.close()
    } catch { case _: Throwable => () }
    val ended = PageServer.within(5.0)(if (client.isAlive) None else Some(true)).nonEmpty
    if (!ended) PageServer.stop(client)
    ended && PageServer.tail(log, 400).contains(" 200 ")
  }

  /** Where the `https:` server answers: `https://127.0.0.1:<port>/`. */
  def https: String = "https://127.0.0.1:" + tls._2 + "/"

  /** A home whose NSS database (`.pki/nssdb`, where Chromium on Linux, Qt WebEngine's among them, looks for the
    * authorities it trusts) trusts the run's certificate, for an app run with it as its HOME: what the spec's app alone
    * trusts, made for the run. Made afresh (a database an earlier run left holds that run's certificate under the same
    * name), and ready once it lists the certificate, trusted, under its name; else it throws, saying what certutil
    * said. */
  def trustingHome(home: File): File = {
    tls
    val db = new File(home, ".pki/nssdb")
    ChromePage.removeAll(db)
    db.mkdirs()
    val log = new File(home, "certutil.log")
    log.delete()
    def certutil(args: String*): Int = PageServer.tool(log, 60, ("certutil" +: args)*)
    val made = certutil("-N", "-d", "sql:" + db.getAbsolutePath, "--empty-password")
    val added = if (made == 0) certutil("-A", "-d", "sql:" + db.getAbsolutePath, "-n", "everyui-spec", "-t", "C,,",
      "-i", cert.getAbsolutePath) else made
    val listed = if (added == 0) certutil("-L", "-d", "sql:" + db.getAbsolutePath, "-n", "everyui-spec") else added
    if (listed != 0 || !trusts(home))
      throw new IllegalStateException("the app's home does not trust the run's certificate (certutil " +
        PageServer.status(listed) + "): " + PageServer.tail(log, 20))
    home
  }

  /** Whether `home`'s NSS database lists the run's certificate as a trusted authority for TLS ("C" in its first trust
    * field), as certutil lists it. */
  def trusts(home: File): Boolean = {
    val log = new File(home, "certutil-list.log")
    val code = PageServer.tool(log, 30, "certutil", "-L", "-d", "sql:" + new File(home, ".pki/nssdb").getAbsolutePath)
    code == 0 && PageServer.lines(log).exists(l => l.startsWith("everyui-spec") &&
      l.trim.split("\\s+").lastOption.exists(_.split(',').headOption.exists(_.contains("C"))))
  }

  /** What the `https:` server and the app's home say as a page over `https:` went wrong (QtWebViewSpec's report): the
    * server still there or not, a TLS client trusting the run's certificate handed a page by it now or not, the
    * server's last lines, and the home's database trusting the certificate or not. */
  def tlsState(home: File): String = if (tlsServers.isEmpty) "the https: server never started" else {
    val (server, port) = try tls catch { case t: Throwable => return "the https: server never served: " + t.getMessage }
    "s_server on " + port + " " + (if (server.isAlive) "running" else "ended (" + PageServer.status(server.exitValue())
      + ")") + "; a page over TLS from it now: " + (if (server.isAlive && handsOver(port)) "handed over" else "none") +
      "; the home trusts the certificate: " + trusts(home) + "; its last lines: " + PageServer.tail(tlsLog, 8)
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
    asked.synchronized { asked(path) = asked.getOrElse(path, 0) + 1 }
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
    tlsServers.foreach(PageServer.stop)
  }
}

object PageServer {
  def mime(name: String): String = name.substring(name.lastIndexOf('.') + 1).toLowerCase match {
    case "html" => "text/html; charset=utf-8"
    case "js" => "text/javascript"
    case "webm" => "video/webm"
    case "mp4" => "video/mp4"
    case _ => "application/octet-stream"
  }

  /** A bound of `seconds` of waiting this process did, asked at each look whether it has run out: a look counts for no
    * more than 350 ms, so a spell in which the process did not run at all (the machine giving its time to others, its
    * pages read back from swap) is not waiting (QtOnDisplay's bound, QtWalk.waited, FxSpec's `waiting`), and a spell
    * counts only as much as this process and what it started (a server, a tool, the web engine) were given of the CPU
    * they asked for (`Progress`). */
  def ran(seconds: Double): () => Boolean = {
    val progress = Progress.own(0.1)
    () => progress.over(seconds)
  }

  /** `look` every 50 ms until it answers, for `seconds` of waiting this process did (`ran`) and no more than `looks`
    * looks (a look that itself waits, a client's, counts for no more than a turn): its answer, or None. */
  def within[T](seconds: Double, looks: Int = Int.MaxValue)(look: => Option[T]): Option[T] = {
    val over = ran(seconds)
    var answer = look
    var looked = 1
    while (answer.isEmpty && !over() && looked < looks) {
      looked += 1
      Thread.sleep(50L)
      answer = look
    }
    answer
  }

  /** `command` run to its end, its output added to `log`, for `seconds` of waiting this process did: its status, or -1
    * where it had not ended by then (stopped). Waited for a short wait at a time until it has ended (`isAlive`): Scala
    * Native's timed `waitFor` can come back for another child that ended (QtOnDisplay). */
  def tool(log: File, seconds: Double, command: String*): Int = {
    val p = new ProcessBuilder(command*).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log))
      .start()
    val over = ran(seconds)
    while (p.isAlive && !over()) p.waitFor(100L, TimeUnit.MILLISECONDS)
    if (p.isAlive) {
      stop(p)
      -1
    } else p.exitValue()
  }

  /** `p` stopped: asked to end, and made to where it has not in ten seconds. */
  def stop(p: Process): Unit = if (p.isAlive) {
    p.destroy()
    val over = ran(10.0)
    while (p.isAlive && !over()) p.waitFor(100L, TimeUnit.MILLISECONDS)
    if (p.isAlive) p.destroyForcibly()
  }

  /** A tool's status in words: -1 is one that had not ended in its bound. */
  def status(code: Int): String = if (code == -1) "not ended in its bound" else "status " + code

  /** Whether `f` holds a certificate in PEM. */
  def pem(f: File): Boolean = f.isFile && tail(f, 1000).contains("-----BEGIN CERTIFICATE-----")

  /** `f`'s lines (none where there is no file). */
  def lines(f: File): List[String] =
    if (!f.isFile) Nil else new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8").linesIterator.toList

  /** `f`'s last `count` lines, one string ("" where there is no file). */
  def tail(f: File, count: Int): String = lines(f).takeRight(count).mkString(" | ")
}
