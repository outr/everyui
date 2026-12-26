package everyui.network

import okhttp3.{Dispatcher, HttpUrl}

/** The clients of the origins in `origins`, made as they are first asked for and again as the origins are set: one whose
  * keys and strictness are the same goes on with its connections, and one whose keys changed, or that is gone, has them closed. Plain
  * JVM, for the specs; `clock` is the time a strict origin's certificate is held to, in milliseconds. */
class PinnedClients(origins: PinnedOrigins, patience: Long = (PinnedOrigin.patience * 1000.0).toLong,
                    clock: () => Long = () => System.currentTimeMillis()) {
  private val dispatcher = new Dispatcher()
  private var seen: List[(String, PinnedOrigin)] = Nil
  private var made: List[PinnedClient] = Nil

  /** The client for `url`, None where it is on no pinned origin. */
  def at(url: String): Option[PinnedClient] = OriginAddress.of(url).flatMap(find)

  /** The same for an address as OkHttp reads it, which is what it connects to. */
  def at(url: HttpUrl): Option[PinnedClient] = PinnedClients.address(url).flatMap(find)

  private def find(address: String): Option[PinnedClient] = current().find(_.address == address)

  private def current(): List[PinnedClient] = synchronized {
    val now = origins.entries
    if (now ne seen) {
      val next = now.map { (address, origin) =>
        val line = made.find(c => c.address == address && c.line.keys == origin.keys && c.line.isStrict == origin.strict)
          .map(_.line).getOrElse(new PinnedLine(origin.keys, dispatcher,
            if (origin.strict) Some(new StrictLeaf(address, clock)) else None))
        new PinnedClient(origin, address, line, patience)
      }
      val gone = made.map(_.line).filterNot(l => next.exists(_.line eq l))
      seen = now
      made = next
      // on a thread of its own: this may be the one that draws, and closing a TLS connection writes to it
      if (gone.nonEmpty) {
        val closing = new Thread(() => gone.foreach(_.close()), "everyui-pins-closing")
        closing.setDaemon(true)
        closing.start()
      }
    }
    made
  }

  /** Every connection and thread let go. */
  def close(): Unit = {
    synchronized(made).foreach(_.line.close())
    dispatcher.executorService().shutdown()
  }
}

object PinnedClients {
  /** Those of `Network.origins`. */
  lazy val app: PinnedClients = new PinnedClients(PinnedOrigins.app)

  /** The origin `url` is on, one way (`OriginAddress`), as OkHttp reads it; None where it is not https. */
  def address(url: HttpUrl): Option[String] = if (!url.isHttps) None else {
    val host = url.host()
    OriginAddress.of("https://" + (if (host.indexOf(':') >= 0) "[" + host + "]" else host) + ":" + url.port().toString)
  }
}
