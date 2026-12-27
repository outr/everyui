package everyui.network

import everyui.network.LeafProblem.{LeafExpired, LeafNotServer, LeafNotYetValid, LeafWrongAddress}
import everyui.network.OriginRefusal.{RefusedCertificate, RefusedHeaders, RefusedKey, RefusedOrigin}

/** `Network.origins` on an Apple TV, an iPhone and an iPad: calls, sockets and pictures are held to a key by the Swift
  * runtime (swift/runtime/PinRuntime.swift), and what it says of one refused is read here. Videos are not: their player
  * sends no headers and asks nobody of a certificate (`AppleOrigins`). */
object OriginPins {
  def pins: Boolean = {
    AppleOrigins.lend()
    true
  }

  /** The refusal the runtime writes as `code` (its PinRefusal's numbers), None for any other number. */
  def refusal(code: Int): Option[OriginRefusal] =
    if (code == -901) Some(RefusedKey)
    else if (code == -902) Some(RefusedCertificate(LeafNotYetValid))
    else if (code == -903) Some(RefusedCertificate(LeafExpired))
    else if (code == -904) Some(RefusedCertificate(LeafWrongAddress))
    else if (code == -905) Some(RefusedCertificate(LeafNotServer))
    else if (code == -906) Some(RefusedHeaders)
    else if (code == -907) Some(RefusedOrigin)
    else None

  /** The failure of a call to `url` that came back with `status`, where that is a pinned origin's refusal. */
  def failure(status: Int, url: String): Option[Throwable] = refusal(status) match {
    case Some(why) =>
      val origin = OriginAddress.of(url).getOrElse("")
      why match {
        case RefusedKey => Some(PinMismatch(origin))
        case RefusedCertificate(problem) => Some(CertificateRefused(origin, problem))
        case other => Some(new RuntimeException(origin + ": " + OriginRefusal.words(other)))
      }
    case None => None
  }
}
