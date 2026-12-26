package everyui.network

/** A call to one of `Network.origins` that what answered at `origin` holds none of the keys of: another server at that
  * address, or the same one with a new key. Nothing of the call was sent. A server that cannot be reached is not this,
  * but the client's own failure. */
case class PinMismatch(origin: String) extends RuntimeException("Wrong key: what answered at " + origin +
  " does not hold a pinned key")
