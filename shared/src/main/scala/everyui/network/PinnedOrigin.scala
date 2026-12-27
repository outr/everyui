package everyui.network

/** A server the app holds to a key it was given somewhere it already trusts (`Network.origins`): a home server with a
  * certificate it signed itself, whose key the app has from its own account.
  *
  *   - `origin`: `https://host` or `https://host:port` alone.
  *   - `keys`: the keys it may have, each the SHA-256 of its certificate's SubjectPublicKeyInfo in base64url or base64,
  *     padded or not. More than one while a new key is brought in. None, or one that cannot be read, refuses the server.
  *   - `headers`: what goes with each request to it and to no other server, read afresh for each, on the request's own
  *     thread. A header the request names itself goes in place of the one here. They do not go with a video
  *     that keeps to paths of its own (`MediaSupport.reaches`).
  *   - `refreshed`: asked once after a 401 to a call or a picture (never a video), on a thread of its own, with what to
  *     answer: the headers to ask again with, once, or None for no new ones, where the 401 stands. No answer within
  *     `PinnedOrigin.patience` seconds is None. It must not itself wait on a request to this origin.
  *   - `strict`: its certificate is held to more than its key, at every handshake and before every request: its dates must
  *     hold by the device's clock, one of its IP names must be the very address `origin` is at (never its common name
  *     nor a DNS name), it must be no authority's, and where it says what it is for, that must include a server's use.
  *     One that fails any is refused with nothing sent, and why is told (`LeafProblem`). The origin must then be at an
  *     IP address.
  *
  * {{{
  *   PinnedOrigin("https://192.168.1.20:8443", keys = List(key), headers = () => List("Authorization" -> auth),
  *     refreshed = answer => account.renew(fresh => answer(Some(List("Authorization" -> fresh)))))
  * }}} */
case class PinnedOrigin(origin: String, keys: List[String], headers: () => List[(String, String)] = () => Nil,
                        refreshed: (Option[List[(String, String)]] => Unit) => Unit = answer => answer(None),
                        strict: Boolean = false) {
  /** The origin alone: neither the headers nor what makes them is ever said. */
  override def toString: String = "PinnedOrigin(" + OriginAddress.of(origin).getOrElse("?") + ")"
}

object PinnedOrigin {
  /** How many seconds `refreshed` has to answer. */
  val patience: Double = 20.0
}
