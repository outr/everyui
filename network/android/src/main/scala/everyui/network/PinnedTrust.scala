package everyui.network

import everyui.network.OriginRefusal.{RefusedCertificate, RefusedKey}
import everyui.passkey.PasskeyBase64Url
import java.security.MessageDigest
import java.security.cert.{Certificate, CertificateException, X509Certificate}
import javax.net.ssl.{HostnameVerifier, SSLPeerUnverifiedException, SSLSession, X509TrustManager}

/** The trust of one pinned origin's own client (`PinnedLine`), and of no other: a server is taken where the key of its
  * own certificate, the first it shows, is among `keys` (`PinnedOrigin.keys`), and for nothing else. That stands in place
  * of the authorities, the host's name and the dates, none of which a certificate a server made for itself can answer
  * for. No keys, or one that cannot be read, takes none.
  *
  * As the host name's verifier it looks at the key again: a TLS session taken up again shows its certificate without the
  * trust manager being asked. With `strict` the certificate is held to that as well (`PinnedOrigin.strict`). */
class PinnedTrust(keys: List[String], strict: Option[StrictLeaf] = None) extends X509TrustManager with HostnameVerifier {
  private val held: List[Array[Byte]] = PinnedTrust.read(keys)

  /** Why the server that shows `chain` is refused, its key looked at first; None where it is taken. */
  private[network] def refusal(chain: Array[? <: Certificate]): Option[PinnedCertificateException] =
    if (chain == null || chain.isEmpty || !holds(chain(0))) Some(new PinnedCertificateException)
    else strict.flatMap(leaf => chain(0) match {
      case c: X509Certificate => leaf.problem(c)
      case _ => Some(LeafProblem.LeafNotServer)
    }).map(why => new PinnedCertificateException(Some(why)))

  private def holds(certificate: Certificate): Boolean = {
    val key = PinnedTrust.digest(certificate)
    held.exists(k => MessageDigest.isEqual(k, key))
  }

  override def checkServerTrusted(chain: Array[X509Certificate], auth: String): Unit =
    refusal(chain).foreach(why => throw why)

  override def checkClientTrusted(chain: Array[X509Certificate], auth: String): Unit =
    throw new CertificateException("no client is trusted here")

  override def getAcceptedIssuers: Array[X509Certificate] = Array.empty[X509Certificate]

  override def verify(host: String, session: SSLSession): Boolean =
    try refusal(session.getPeerCertificates).isEmpty
    catch { case _: SSLPeerUnverifiedException => false }
}

object PinnedTrust {
  /** The SHA-256s `keys` write; none where any of them is no such thing, so that a list with a mistake in it refuses the
    * server rather than holding it to the rest. (By hand: java.util.Base64 is Android 8's.) */
  private[network] def read(keys: List[String]): List[Array[Byte]] = {
    val all = keys.map(k => PasskeyBase64Url.decode(k.trim).filter(_.length == 32))
    if (all.exists(_.isEmpty)) Nil else all.flatten
  }

  private def digest(certificate: Certificate): Array[Byte] =
    MessageDigest.getInstance("SHA-256").digest(certificate.getPublicKey.getEncoded)

  /** `certificate`'s key as `PinnedOrigin.keys` has it: its SubjectPublicKeyInfo's SHA-256, in base64url. */
  def key(certificate: Certificate): String = PasskeyBase64Url.encode(digest(certificate))

  /** What `t`, a connection's failure, says of the server where it is one refused, by the trust manager or the verifier;
    * None for any other failure. The verifier says no more than no. For a `strict` origin that is right after a
    * handshake whose certificate was good, so it can only have run out in between. */
  def refused(t: Throwable, strict: Boolean): Option[OriginRefusal] = {
    val causes = Iterator.iterate(t)(_.getCause).takeWhile(_ != null).take(12).toList
    causes.collectFirst { case e: PinnedCertificateException => e.problem.map(RefusedCertificate(_)).getOrElse(RefusedKey) }
      .orElse(Option(t.getSuppressed).toList.flatten.filter(_ ne t).flatMap(s => refused(s, strict)).headOption)
      .orElse(causes.collectFirst { case _: SSLPeerUnverifiedException =>
        if (strict) RefusedCertificate(LeafProblem.LeafExpired) else RefusedKey
      })
  }
}
