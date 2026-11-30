package everyui.network

import everyui.log.NetworkTrace
import spice.http.{ConnectionStatus, WebSocket}

/** A socket watched for `NetworkTrace` (made only while it is on): as it opens and closes, with how long it took to
  * open from being made; and a window at a time, the frames sent and heard with their bytes and the largest (a text
  * frame by its characters; a binary one by its bytes where the backend can tell, `NetworkBackend.sizeOf`), each frame
  * `NetworkTrace.largeBytes` or larger told by itself. */
final class SocketTrace(url: String, ws: WebSocket) {
  private val address = NetworkTrace.address(url)
  private val made = System.currentTimeMillis()
  private var sent = 0
  private var heard = 0
  private var sentBytes = 0.0
  private var heardBytes = 0.0
  private var largestSent = 0.0
  private var largestHeard = 0.0
  @volatile private var closed = false

  ws.status.attach { s =>
    if (s == ConnectionStatus.Open)
      NetworkTrace.heard("socket open", address, List("ms" -> (System.currentTimeMillis() - made).toString))
    else if (s == ConnectionStatus.Closed) {
      closed = true
      val open = ((System.currentTimeMillis() - made) / 1000L).toString + "s"
      NetworkTrace.heard("socket closed", address, List("open" -> open))
    }
  }
  ws.send.text.attach(t => out(t.length.toDouble, "text"))
  ws.receive.text.attach(t => in(t.length.toDouble, "text"))
  ws.send.binary.attach(b => out(NetworkBackend.sizeOf(b).toDouble, "binary"))
  ws.receive.binary.attach(b => in(NetworkBackend.sizeOf(b).toDouble, "binary"))
  NetworkTrace.watch(() => window())

  private def out(bytes: Double, kind: String): Unit = synchronized {
    sent += 1
    if (bytes > 0.0) sentBytes += bytes
    if (bytes > largestSent) largestSent = bytes
    if (bytes >= NetworkTrace.largeBytes) NetworkTrace.large("socket frame", bytes, address, kind + " frame sent")
  }

  private def in(bytes: Double, kind: String): Unit = synchronized {
    heard += 1
    if (bytes > 0.0) heardBytes += bytes
    if (bytes > largestHeard) largestHeard = bytes
    if (bytes >= NetworkTrace.largeBytes) NetworkTrace.large("socket frame", bytes, address, kind + " frame heard")
  }

  // the window's frames, said where there were any; whether it is to be asked again
  private def window(): Boolean = {
    val said = synchronized {
      val fields = List("sent" -> sent.toString, "sentBytes" -> math.round(sentBytes).toString,
        "largestSent" -> math.round(largestSent).toString, "heard" -> heard.toString,
        "heardBytes" -> math.round(heardBytes).toString, "largestHeard" -> math.round(largestHeard).toString)
      val any = sent > 0 || heard > 0
      sent = 0
      heard = 0
      sentBytes = 0.0
      heardBytes = 0.0
      largestSent = 0.0
      largestHeard = 0.0
      if (any) fields else Nil
    }
    if (said.nonEmpty) NetworkTrace.heard("socket frames", address, said)
    !closed
  }
}
