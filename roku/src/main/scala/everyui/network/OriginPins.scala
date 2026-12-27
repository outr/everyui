package everyui.network

/** `Network.origins` on a Roku, whose requests have no way to be held to a key: none is made to one. */
object OriginPins {
  def pins: Boolean = false

  /** What a request's negative status says of a pinned origin: nothing here, where it is the Roku's own. */
  def failure(status: Int, url: String): Option[Throwable] = None
}
