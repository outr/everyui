package everyui.network

import java.io.{File, FileInputStream}
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.{KeyManagerFactory, SSLContext}

/** A certificate as a home server makes itself one: an EC leaf it signed, for its IP address, for a server's use, saying
  * nothing of authorities and good for a year. Made by the JDK's own keytool. */
final class SelfSigned private (store: KeyStore) {
  val certificate: X509Certificate = store.getCertificate("server").asInstanceOf[X509Certificate]

  /** Its key as an app is given it, worked out apart from the code under test. */
  val key: String = java.util.Base64.getUrlEncoder.withoutPadding.encodeToString(
    java.security.MessageDigest.getInstance("SHA-256").digest(certificate.getPublicKey.getEncoded))

  def context: SSLContext = {
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm)
    keys.init(store, SelfSigned.password.toCharArray)
    val made = SSLContext.getInstance("TLS")
    made.init(keys.getKeyManagers, null, null)
    made
  }
}

object SelfSigned {
  private val password = "changeit"

  /** Two servers' keys, each made once. */
  lazy val first: SelfSigned = make()
  lazy val second: SelfSigned = make()

  private def make(): SelfSigned = {
    val file = File.createTempFile("everyui-pinned", ".p12")
    file.delete()
    try {
      val tool = new File(new File(System.getProperty("java.home"), "bin"), "keytool").getPath
      val made = new ProcessBuilder(tool, "-genkeypair", "-alias", "server", "-keyalg", "EC", "-groupname", "secp256r1",
        "-sigalg", "SHA256withECDSA", "-dname", "CN=Home server", "-validity", "365", "-ext", "san=ip:127.0.0.1",
        "-ext", "eku=serverAuth", "-storetype", "PKCS12", "-keystore", file.getPath, "-storepass", password)
        .redirectErrorStream(true).start()
      val said = new String(made.getInputStream.readAllBytes(), "UTF-8")
      if (made.waitFor() != 0) throw new IllegalStateException("keytool: " + said)
      val store = KeyStore.getInstance("PKCS12")
      val in = new FileInputStream(file)
      try store.load(in, password.toCharArray) finally in.close()
      new SelfSigned(store)
    }
    finally file.delete()
  }
}
