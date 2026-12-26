package everyui.network

import rapid.Task
import spice.http.WebSocket
import spice.http.client.{HttpClient, JSHttpClientImplementation}

/** The web: Spice's client over the browser's `WebSocket` and `fetch`. */
object NetworkBackend {
  /** Where relative URLs go when the app names nowhere (`Network.origin`): the page's origin. */
  def origin(): String = {
    val location = scala.scalajs.js.Dynamic.global.selectDynamic("location")
    if (scala.scalajs.js.isUndefined(location)) "" else location.origin.asInstanceOf[String]
  }
  private lazy val client: HttpClient = SpiceHttp.client(JSHttpClientImplementation)
  def webSocket(url: String): WebSocket = SpiceHttp.webSocket(client, url)
  /** A binary frame's bytes, for a diagnostic (`SocketTrace`). */
  def sizeOf(data: spice.http.BinaryData): Long = data match {
    case spice.http.client.BlobData(blob) => blob.size.toLong
    case _ => SpiceHttp.sizeOf(data)
  }
  /** Whether a server can be held to a key here (`Network.origins`): not yet. */
  def pins: Boolean = false
  /** A multipart form goes as the browser's own FormData (`WebForm`); anything else through Spice's client. */
  def http(call: HttpCall): Task[HttpResult] = if (call.parts.nonEmpty) WebForm.send(call) else SpiceHttp.call(client, call)
}
