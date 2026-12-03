package spice.http.client

import scala.concurrent.duration.FiniteDuration

/** Spice's JDK client for EveryUI's network module on the JVM (the desktop, Qt's JVM edition): `JVMHttpClientImplementation`
  * but for its sockets, which carry the headers they open with (`HeaderedJvmInstance`). */
object EveryUIJvmClient extends HttpClientImplementation {
  override def connectionPool(maxIdleConnections: Int, keepAlive: FiniteDuration): ConnectionPool =
    JVMHttpClientImplementation.connectionPool(maxIdleConnections, keepAlive)

  override protected def createInstance(client: HttpClient): HttpClientInstance = new HeaderedJvmInstance(client)
}
