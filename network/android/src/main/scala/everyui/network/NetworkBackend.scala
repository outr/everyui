package everyui.network

import rapid.Task
import spice.http.WebSocket
import spice.http.client.{HttpClient, OkHttpClientImplementation, OkHttpWebSocket}
import spice.net.URL

/** Android: Spice's client over OkHttp (the platform has no `java.net.http`). */
object NetworkBackend {
  /** Where relative URLs go when the app names nowhere (`Network.origin`): nowhere, off the web. */
  def origin(): String = ""
  // Android's runtime has no virtual threads (Loom): rapid runs its fibers on a thread pool instead.
  rapid.Task.Virtual = false
  // An APK carries no `moduload.list` resource for Spice to find its client by, so it is named here.
  SpiceHttp.use(OkHttpClientImplementation)

  /** Runs the object's initialiser; the activity calls it before anything starts a Task. And makes the sockets'
    * client now, on a thread of its own: making it indexes every root the device trusts, a fifth of a second on a
    * television, which the first socket opened paid for on the thread that draws, in the middle of the first screen. A
    * socket made and never opened is what makes it: it connects nothing, and it is dropped. */
  def init(): Unit = {
    val warm = new Thread(new Runnable {
      override def run(): Unit = try SpiceHttp.webSocket(client, "wss://localhost/") catch { case _: Throwable => () }
    }, "everyui-network-warm")
    warm.setDaemon(true)
    warm.start()
  }

  private lazy val client: HttpClient = SpiceHttp.client(OkHttpClientImplementation)
  // (with EveryUI's User-Agent, `UserAgent`, in place of the client's own)
  // (one to a pinned origin on that origin's own client, whose gate gives it the agent and the origin's headers)
  def webSocket(url: String): WebSocket = PinnedClients.app.at(url) match {
    case Some(pinned) => new OkHttpWebSocket(URL.parse(url), pinned.sockets)
    case None => SpiceHttp.webSocket(client, url, SpiceHttp.agentHeaders)
  }
  /** A binary frame's bytes, for a diagnostic (`SocketTrace`). */
  def sizeOf(data: spice.http.BinaryData): Long = SpiceHttp.sizeOf(data)
  /** Whether a server can be held to a key here (`Network.origins`): it can. */
  def pins: Boolean = true
  /** A call to a pinned origin goes on that origin's own client (`PinnedCall`), any other on Spice's. */
  def http(call: HttpCall): Task[HttpResult] = Task.defer(PinnedClients.app.at(call.url) match {
    case Some(pinned) => PinnedCall.send(pinned, call)
    case None => SpiceHttp.call(client, SpiceHttp.withAgent(call))
  })
}
