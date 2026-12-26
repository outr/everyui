package everyui.network

import everyui.network.LeafProblem.{LeafExpired, LeafNotServer, LeafNotYetValid, LeafWrongAddress}
import java.security.cert.X509Certificate
import java.util.Date
import scala.jdk.CollectionConverters.*
import scala.util.control.NonFatal

/** What a strict origin (`PinnedOrigin.strict`) asks of the certificate at `address` beside its key: its dates hold now,
  * an IP name of its own is the very address the origin is at, it is no authority, and where it says what it is for, a
  * server's use is among it. One that cannot be read is refused. `clock` is the time in milliseconds. */
private[network] class StrictLeaf(address: String, clock: () => Long) {
  // an origin at a name has none, and nothing answers for it
  private val home: Option[String] = OriginAddress.literal(address)

  /** The first thing wrong with `certificate`, None where it is good. */
  def problem(certificate: X509Certificate): Option[LeafProblem] = try {
    val now = new Date(clock())
    if (now.before(certificate.getNotBefore)) Some(LeafNotYetValid)
    else if (now.after(certificate.getNotAfter)) Some(LeafExpired)
    else if (certificate.getBasicConstraints != -1 || !serves(certificate)) Some(LeafNotServer)
    else if (!named(certificate)) Some(LeafWrongAddress)
    else None
  }
  catch { case NonFatal(_) => Some(LeafNotServer) }

  private def serves(certificate: X509Certificate): Boolean =
    Option(certificate.getExtendedKeyUsage).forall(_.contains(StrictLeaf.serverAuth))

  // the common name and the DNS names are never looked at
  private def named(certificate: X509Certificate): Boolean = home.exists { ip =>
    Option(certificate.getSubjectAlternativeNames).exists(_.asScala.exists { name =>
      name.get(0) == StrictLeaf.ipName && OriginAddress.ip(name.get(1).toString).contains(ip)
    })
  }
}

private[network] object StrictLeaf {
  private val serverAuth = "1.3.6.1.5.5.7.3.1"
  // a GeneralName's iPAddress
  private val ipName: Integer = Integer.valueOf(7)
}
