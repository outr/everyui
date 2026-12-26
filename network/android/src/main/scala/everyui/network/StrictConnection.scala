package everyui.network

import javax.net.ssl.{SSLPeerUnverifiedException, SSLSocket}
import okhttp3.{Interceptor, Response}
import scala.util.Try

/** A strict origin's certificate (`PinnedOrigin.strict`) looked at again as each request is about to be sent, since the
  * connection it goes on may have been made while the certificate still held. One that no longer does fails the request
  * unsent, and its connection is closed, so the next request makes a new one. */
private[network] class StrictConnection(trust: PinnedTrust) extends Interceptor {
  override def intercept(chain: Interceptor.Chain): Response = {
    val socket = chain.connection().socket()
    val why = socket match {
      case s: SSLSocket => trust.refusal(Try(s.getSession.getPeerCertificates).getOrElse(null))
      case _ => Some(new PinnedCertificateException)
    }
    why.foreach { w =>
      Try(socket.close())
      // (one OkHttp does not try again)
      val refused = new SSLPeerUnverifiedException("the certificate no longer holds")
      refused.initCause(w)
      throw refused
    }
    chain.proceed(chain.request())
  }
}
