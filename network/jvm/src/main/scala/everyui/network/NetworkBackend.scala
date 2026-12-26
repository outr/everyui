package everyui.network

import rapid.Task
import spice.http.WebSocket
import spice.http.client.{HttpClient, JVMHttpClientImplementation}

/** The desktop: Spice's client over the JDK's `java.net.http` (HTTP/2, WebSocket, TLS). */
object NetworkBackend {
  /** Where relative URLs go when the app names nowhere (`Network.origin`): nowhere, off the web. */
  def origin(): String = ""
  // a native image has no resources for moduload to scan, so the implementation is named (a no-op where it already is)
  SpiceHttp.use(JVMHttpClientImplementation)
  // (its sockets carrying the headers they open with, as spice's JVM socket does from 1.10.22)
  private lazy val client: HttpClient = SpiceHttp.client(JVMHttpClientImplementation)
  // (with EveryUI's User-Agent, `UserAgent`, in place of the client's own)
  def webSocket(url: String): WebSocket = SpiceHttp.webSocket(client, url, SpiceHttp.agentHeaders)
  /** A binary frame's bytes, for a diagnostic (`SocketTrace`). */
  def sizeOf(data: spice.http.BinaryData): Long = SpiceHttp.sizeOf(data)
  /** Whether a server can be held to a key here (`Network.origins`): not yet. */
  def pins: Boolean = false
  def http(call: HttpCall): Task[HttpResult] = SpiceHttp.call(client, SpiceHttp.withAgent(call))
}
