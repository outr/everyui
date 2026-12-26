package everyui.network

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
  * trust manager being asked. */
class PinnedTrust(keys: List[String]) extends X509TrustManager with HostnameVerifier {
  private val held: List[Array[Byte]] = PinnedTrust.read(keys)

  private def holds(certificate: Certificate): Boolean = {
    val key = PinnedTrust.digest(certificate)
    held.exists(k => MessageDigest.isEqual(k, key))
  }

  override def checkServerTrusted(chain: Array[X509Certificate], auth: String): Unit =
    if (chain == null || chain.isEmpty || !holds(chain(0))) throw new PinnedCertificateException

  override def checkClientTrusted(chain: Array[X509Certificate], auth: String): Unit =
    throw new CertificateException("no client is trusted here")

  override def getAcceptedIssuers: Array[X509Certificate] = Array.empty[X509Certificate]

  override def verify(host: String, session: SSLSession): Boolean =
    try session.getPeerCertificates.headOption.exists(holds)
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

  /** Whether `t`, a connection's failure, is a server that did not hold a pinned key: the trust manager's refusal, or
    * the verifier's. */
  def refused(t: Throwable): Boolean =
    Iterator.iterate(t)(_.getCause).takeWhile(_ != null).take(12).exists {
      case _: PinnedCertificateException => true
      case _: SSLPeerUnverifiedException => true
      case _ => false
    } || Option(t.getSuppressed).exists(_.exists(s => (s ne t) && refused(s)))
}
