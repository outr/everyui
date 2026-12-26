package everyui.network

/** A call to one of `Network.origins` on a platform that cannot hold a server to a key (`Network.pins`): it was not
  * sent, as it would have gone out unpinned. */
case class PinUnsupported(origin: String) extends RuntimeException(origin + " cannot be pinned here")
