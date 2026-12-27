package everyui.network

import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.net.ssl.{SSLContext, SSLSocketFactory, TrustManager}
import okhttp3.{ConnectionPool, ConnectionSpec, Dispatcher, OkHttpClient}

/** The connections to one pinned origin under one list of keys: an OkHttp client that trusts those keys alone
  * (`PinnedTrust`), speaks nothing but TLS and follows no redirect. It goes through no proxy, the device's own included:
  * the server is on a network of the user's, and what is between is nobody else's to carry. Another list of keys is
  * another line, with its own TLS sessions and its own connections, so none made under an old key is used again. A
  * `strict` one takes up no session again (`StrictSockets`), and looks at the certificate for every request
  * (`StrictConnection`). */
private[network] class PinnedLine(val keys: List[String], dispatcher: Dispatcher, strict: Option[StrictLeaf] = None) {
  private val pool = new ConnectionPool()

  def isStrict: Boolean = strict.nonEmpty

  lazy val client: OkHttpClient = {
    val trust = new PinnedTrust(keys, strict)
    val built = new OkHttpClient.Builder()
      .sslSocketFactory(if (isStrict) new StrictSockets(trust) else PinnedLine.sockets(trust), trust)
      .hostnameVerifier(trust)
      .connectionSpecs(java.util.Collections.singletonList(ConnectionSpec.MODERN_TLS))
      .proxy(Proxy.NO_PROXY)
      .followRedirects(false)
      .followSslRedirects(false)
      .connectionPool(pool)
      .dispatcher(dispatcher)
      .connectTimeout(PinnedLine.seconds, TimeUnit.SECONDS)
      .readTimeout(PinnedLine.seconds, TimeUnit.SECONDS)
      .writeTimeout(PinnedLine.seconds, TimeUnit.SECONDS)
      .pingInterval(SpiceHttp.ping.toMillis, TimeUnit.MILLISECONDS)
    if (isStrict) built.addNetworkInterceptor(new StrictConnection(trust))
    built.build()
  }

  /** Its idle connections closed; one still answering a request is, once it has, not used again. */
  def close(): Unit = pool.evictAll()
}

private[network] object PinnedLine {
  /** How long a call waits to connect, and for each read and write, where it says no `timeout`: as Spice's client. */
  val seconds: Long = 60L

  private def sockets(trust: PinnedTrust): SSLSocketFactory = {
    val context = SSLContext.getInstance("TLS")
    context.init(null, Array[TrustManager](trust), null)
    context.getSocketFactory
  }
}
