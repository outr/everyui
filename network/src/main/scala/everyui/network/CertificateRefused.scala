package everyui.network

/** A call to a strict one of `Network.origins` (`PinnedOrigin.strict`) whose server, at `origin`, holds a pinned key but
  * shows a certificate that is not good: `why`. Nothing of the call was sent. Another key is a `PinMismatch`. */
case class CertificateRefused(origin: String, why: LeafProblem)
  extends RuntimeException("Refused " + origin + ": " + LeafProblem.words(why))
