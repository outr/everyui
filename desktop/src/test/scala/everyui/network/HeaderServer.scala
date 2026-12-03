package everyui.network

import java.io.{BufferedReader, InputStreamReader}
import java.net.{InetAddress, ServerSocket}

/** A server of a spec's own on this machine alone (127.0.0.1), a socket by hand (Scala Native has no HTTP server), that
  * keeps each request's headers as they came and answers `ok`: a socket's opening too (its handshake is a request like
  * any other), which it then refuses. On the JVM and Scala Native alike (the desktop's and Qt's specs). */
final class HeaderServer {
  private val socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
  @volatile private var open = true
  @volatile private var heard = List.empty[(String, Map[String, String])]

  /** Where it answers: `http://127.0.0.1:<port>/`. */
  val http: String = "http://127.0.0.1:" + socket.getLocalPort + "/"
  /** The same for a socket: `ws://127.0.0.1:<port>/`. */
  val ws: String = "ws://127.0.0.1:" + socket.getLocalPort + "/"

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

  /** Each request's first line and headers (their names in lower case), in the order they came. */
  def requests: List[(String, Map[String, String])] = synchronized(heard)

  /** The requests whose first line has `path` in it, waited for up to `seconds` for one to come. */
  def to(path: String, seconds: Double = 10.0): List[Map[String, String]] = {
    val until = System.nanoTime() + (seconds * 1e9).toLong
    def now = requests.filter(_._1.contains(" /" + path + " ")).map(_._2)
    while (now.isEmpty && System.nanoTime() < until) Thread.sleep(20L)
    now
  }

  def close(): Unit = {
    open = false
    socket.close()
  }
}
