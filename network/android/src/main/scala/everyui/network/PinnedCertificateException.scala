package everyui.network

/** A server's certificate refused (`PinnedTrust`): its key is not among those its origin is held to, or it is but the
  * origin is strict and something else is wrong with it (`problem`). */
class PinnedCertificateException(val problem: Option[LeafProblem] = None) extends java.security.cert.CertificateException(
  problem.map(LeafProblem.words).getOrElse("the certificate does not hold a pinned key"))
