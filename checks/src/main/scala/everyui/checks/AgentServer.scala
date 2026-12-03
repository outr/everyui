package everyui.checks

import java.io.{BufferedReader, InputStreamReader}
import java.net.{InetAddress, ServerSocket}

/** AgentAndroidCheck's server, on this machine alone (127.0.0.1; the emulator reaches it through `adb reverse`): keeps
  * each request's first line and headers as they came and answers `ok`, a socket's opening too (its handshake is a
  * request like any other), which it then refuses. As the desktop's specs' HeaderServer. */
final class AgentServer {
  private val socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
  @volatile private var open = true
  @volatile private var heard = List.empty[(String, Map[String, String])]

  val port: Int = socket.getLocalPort

  private val serving = new Thread(() => {
    while (open) {
      try {
        val s = socket.accept()
        try {
          val in = new BufferedReader(new InputStreamReader(s.getInputStream, "UTF-8"))
          val first = Option(in.readLine()).getOrElse("")
          var headers = Map.empty[String, String]
          var line = in.readLine()
          while (line != null && line.nonEmpty) {
            val colon = line.indexOf(':')
            if (colon > 0) headers += line.substring(0, colon).trim.toLowerCase -> line.substring(colon + 1).trim
            line = in.readLine()
          }
          synchronized { heard = heard :+ (first -> headers) }
          val out = s.getOutputStream
          out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
            .getBytes("UTF-8"))
          out.flush()
        } finally s.close()
      } catch { case _: Throwable => () }
    }
  })
  serving.setDaemon(true)
  serving.start()

  /** The headers (their names in lower case) of the requests whose first line has `path` in it, waited for up to
    * `seconds` for one to come. */
  def to(path: String, seconds: Double): List[Map[String, String]] = {
    val until = System.nanoTime() + (seconds * 1e9).toLong
    def now = synchronized(heard).filter(_._1.contains(" /" + path + " ")).map(_._2)
    while (now.isEmpty && System.nanoTime() < until) Thread.sleep(50L)
    now
  }

  def close(): Unit = {
    open = false
    socket.close()
  }
}
