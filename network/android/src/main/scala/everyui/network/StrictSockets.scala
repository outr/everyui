package everyui.network

import java.net.{InetAddress, Socket}
import javax.net.ssl.{SSLContext, SSLSocketFactory, TrustManager}

/** The TLS sockets of a strict origin (`PinnedOrigin.strict`), each of a context of its own, so none takes up another's
  * session: every connection is a full handshake, whose certificate `trust` is asked about as it is now, and a server
  * with a renewed certificate is never met with the session of its old one. */
private[network] class StrictSockets(trust: PinnedTrust) extends SSLSocketFactory {
  private lazy val suites: SSLSocketFactory = fresh()

  private def fresh(): SSLSocketFactory = {
    val context = SSLContext.getInstance("TLS")
    context.init(null, Array[TrustManager](trust), null)
    context.getSocketFactory
  }

  override def getDefaultCipherSuites: Array[String] = suites.getDefaultCipherSuites
  override def getSupportedCipherSuites: Array[String] = suites.getSupportedCipherSuites
  override def createSocket(): Socket = fresh().createSocket()
  override def createSocket(over: Socket, host: String, port: Int, autoClose: Boolean): Socket =
    fresh().createSocket(over, host, port, autoClose)
  override def createSocket(host: String, port: Int): Socket = fresh().createSocket(host, port)
  override def createSocket(host: String, port: Int, from: InetAddress, fromPort: Int): Socket =
    fresh().createSocket(host, port, from, fromPort)
  override def createSocket(host: InetAddress, port: Int): Socket = fresh().createSocket(host, port)
  override def createSocket(host: InetAddress, port: Int, from: InetAddress, fromPort: Int): Socket =
    fresh().createSocket(host, port, from, fromPort)
}
