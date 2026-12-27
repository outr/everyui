package everyui.network

import java.util.concurrent.TimeUnit
import okhttp3.{ConnectionPool, Dispatcher, OkHttpClient}

/** One of `Network.origins` as Android asks it, at `address` (`OriginAddress`): the clients of a call, a picture and a
  * video, each through the gate (`PinnedGate`) and all with the trust of one line. Calls and pictures share its
  * connections; a player has its own, as it closes them outright. */
class PinnedClient private[network] (val origin: PinnedOrigin, val address: String, private[network] val line: PinnedLine,
                                     patience: Long) {
  private val refresh = new OriginRefresh(origin.refreshed, patience)

  private def gated(media: Boolean, reaches: Option[String => Boolean] = None): OkHttpClient.Builder =
    line.client.newBuilder()
      .addInterceptor(new PinnedGate(origin, address, if (media) None else Some(refresh), media, reaches))

  /** For calls. */
  lazy val calls: OkHttpClient = gated(media = false).build()

  /** For sockets. A strict origin's are each opened on a connection of their own, as OkHttp looks at no certificate
    * again (`StrictConnection`) for one opened on a connection it has. */
  lazy val sockets: OkHttpClient =
    if (line.isStrict) calls.newBuilder().connectionPool(new ConnectionPool(0, 1L, TimeUnit.SECONDS)).build() else calls

  /** For a call that may take `seconds` (0 for as long as any), kept as Spice's client keeps it. */
  def calling(seconds: Double): OkHttpClient = if (seconds <= 0.0) calls else {
    val ms = math.max(1L, (seconds * 1000.0).toLong)
    calls.newBuilder().connectTimeout(ms, TimeUnit.MILLISECONDS).readTimeout(ms, TimeUnit.MILLISECONDS)
      .writeTimeout(ms, TimeUnit.MILLISECONDS).build()
  }

  /** For pictures and other files, waited for as long as those from anywhere else are. */
  lazy val files: OkHttpClient = waiting(calls.newBuilder())

  /** For parts of a video's own file (its thumbnails): a video's rules on the shared connections. */
  lazy val ranges: OkHttpClient = waiting(gated(media = true))

  private def waiting(from: OkHttpClient.Builder): OkHttpClient =
    from.connectTimeout(10L, TimeUnit.SECONDS).readTimeout(20L, TimeUnit.SECONDS).build()

  /** One player's, with connections of its own, set up by `tune` (its timeouts, its sockets), asking only for what
    * `reaches` takes (`PinnedGate`) and for one `version` of its file. */
  private[network] def media(tune: OkHttpClient.Builder => Unit, reaches: Option[String => Boolean],
                             version: Option[PinnedVersion]): OkHttpClient = {
    val from = gated(media = true, reaches).connectionPool(new ConnectionPool()).dispatcher(new Dispatcher())
    // (inside the gate, which has refused what may not be asked and tells a session's end from a changed file)
    version.foreach(v => from.addInterceptor(v))
    tune(from)
    from.build()
  }
}
