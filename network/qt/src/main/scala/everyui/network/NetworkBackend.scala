package everyui.network

import rapid.Task
import spice.http.WebSocket
import spice.http.client.{CurlHttpClientImplementation, HttpClient}

/** The Qt backend: Spice's client over libcurl (HTTP/2, WebSocket, TLS), on Scala Native. */
object NetworkBackend {
  /** Where relative URLs go when the app names nowhere (`Network.origin`): nowhere, off the web. */
  def origin(): String = ""
  SpiceHttp.use(CurlHttpClientImplementation)
  private lazy val client: HttpClient = SpiceHttp.client(CurlHttpClientImplementation)
  // (with EveryUI's User-Agent, `UserAgent`, in place of the client's own)
  def webSocket(url: String): WebSocket = SpiceHttp.webSocket(client, url, SpiceHttp.agentHeaders)
  /** A binary frame's bytes, for a diagnostic (`SocketTrace`). */
  def sizeOf(data: spice.http.BinaryData): Long = SpiceHttp.sizeOf(data)
  /** Whether a server can be held to a key here (`Network.origins`): not yet. */
  def pins: Boolean = false
  def http(call: HttpCall): Task[HttpResult] = SpiceHttp.call(client, SpiceHttp.withAgent(call))
}
