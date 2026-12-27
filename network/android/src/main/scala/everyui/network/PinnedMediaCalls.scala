package everyui.network

import everyui.network.OriginRefusal.{RefusedOrigin, RefusedUnpinned}
import java.util.concurrent.TimeUnit
import okhttp3.{Call, HttpUrl, Interceptor, OkHttpClient, Request, Response}

/** What one player's requests are made with, `film` being its source. On a pinned origin, everything of it (playlists,
  * segments, keys, captions) goes to that origin through its own client, and what names any other is refused unsent, so
  * the headers it goes with reach nobody else. Off one, its requests go through `ordinary` as ever, but for any to a
  * pinned origin (captions beside a film from elsewhere), which that origin's client makes.
  *
  * `tune` sets a pinned client up as the player's own is: its timeouts and its sockets. With `reaches`
  * (`MediaSupport.reaches`) no path of a pinned origin but those it takes is asked for, and the origin's own headers do
  * not go. A `progressive` film, a file rather than a playlist, is held to the version it began as (`PinnedVersion`).
  * Plain JVM, for the specs. */
class PinnedMediaCalls(film: String, ordinary: OkHttpClient, clients: PinnedClients, tune: OkHttpClient.Builder => Unit,
                       reaches: Option[String => Boolean] = None, progressive: Boolean = false) extends Call.Factory {
  // kept as it was opened: an origin no longer pinned does not free its film to go anywhere
  private val home: Option[String] = clients.at(film).map(_.address)
  // one for the source, whichever client asks: the origins set again make another
  private val version: Option[PinnedVersion] = if (!progressive) None else home.flatMap(address =>
    Option(HttpUrl.parse(film)).map(url => new PinnedVersion(url, address, reaches.nonEmpty)))
  private var made: List[(PinnedClient, OkHttpClient)] = Nil

  /** The pinned origin the film is on, where it is on one. */
  def address: Option[String] = home
  def pinned: Boolean = home.nonEmpty

  override def newCall(request: Request): Call = clients.at(request.url()) match {
    case Some(client) if home.forall(_ == client.address) => media(client).newCall(request)
    // (a source held to paths goes nowhere but to a pinned origin: what is off one is not held to anything)
    case None if home.isEmpty && reaches.isEmpty => ordinary.newCall(request)
    case _ =>
      val same = home.isEmpty || PinnedClients.address(request.url()) == home
      refused(new PinnedFailure(if (same) RefusedUnpinned else RefusedOrigin, home.getOrElse(""))).newCall(request)
  }

  private def media(client: PinnedClient): OkHttpClient = synchronized {
    made.find(_._1 eq client).map(_._2).getOrElse {
      val next = client.media(tune, reaches, version)
      made = (client, next) :: made
      next
    }
  }

  // a client that fails before it connects to anything
  private def refused(why: PinnedFailure): OkHttpClient = ordinary.newBuilder().addInterceptor(new Interceptor {
    override def intercept(chain: Interceptor.Chain): Response = throw why
  }).build()

  /** Every idle connection of the pinned clients closed, as the player reopens its file. */
  def evict(): Unit = synchronized(made).foreach(_._2.connectionPool().evictAll())

  /** The pinned clients' threads and connections let go, once nothing more is asked. */
  def close(): Unit = {
    evict()
    synchronized(made).foreach { (_, client) =>
      val threads = client.dispatcher().executorService()
      threads.shutdown()
      threads.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }
}
