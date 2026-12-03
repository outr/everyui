package spice.http.client

import spice.http.{Headers, WebSocket}
import spice.net.URL

/** Spice's JDK client (`JVMHttpClientInstance`) whose sockets open with the headers they are given, which spice's own
  * drops (as of spice 1.10.21): each socket is spice's own JVM socket over the same JDK client, but for its opening,
  * which carries them (`HeaderedJdkClient`). In EveryUI's network module on the JVM (`EveryUIJvmClient`) until spice's
  * socket passes them on itself. */
final class HeaderedJvmInstance(client: HttpClient) extends JVMHttpClientInstance(client) {
  override def webSocket(url: URL, headers: Headers): WebSocket = {
    val shared = jvmClient
    val pairs = headers.map.toList.flatMap((k, vs) => vs.map(v => k -> v))
    new JVMHttpClientWebSocket(url, new JVMHttpClientInstance(client) {
      override private[client] lazy val jvmClient: java.net.http.HttpClient = new HeaderedJdkClient(shared, () => pairs)
    })
  }
}
