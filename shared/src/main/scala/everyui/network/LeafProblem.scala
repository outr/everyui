package everyui.network

/** What is wrong with the certificate of a strict origin (`PinnedOrigin.strict`) that does hold a pinned key: the server
  * is the one the app knows, so what mends it is a clock, an address or a new certificate, never a new key. Its cases'
  * names are their own, as `OriginRefusal`'s are. */
sealed trait LeafProblem

object LeafProblem {
  /** Its dates begin later than this device's clock says it is: that clock, or the server's when it was made, is wrong. */
  case object LeafNotYetValid extends LeafProblem
  /** Its dates are over by this device's clock: it was not renewed, or the clock is wrong. */
  case object LeafExpired extends LeafProblem
  /** None of its IP names is the address the origin is at. */
  case object LeafWrongAddress extends LeafProblem
  /** It is an authority's, or for some other use than a server's, or cannot be read. */
  case object LeafNotServer extends LeafProblem

  /** `why` in words, for a log. */
  def words(why: LeafProblem): String = why match {
    case LeafNotYetValid => "its certificate is not valid yet by this device's clock"
    case LeafExpired => "its certificate has run out by this device's clock"
    case LeafWrongAddress => "its certificate is not for this address"
    case LeafNotServer => "its certificate is not a server's own"
  }
}
