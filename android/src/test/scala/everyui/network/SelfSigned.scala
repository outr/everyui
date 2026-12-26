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

  /** One with these `extensions` (as keytool writes them) and common `name` in place of the usual. */
  def of(extensions: List[String], name: String = "Home server"): SelfSigned = make(extensions, name)

  /** A home server's certificate and the one it made itself next, of the same key pair. */
  lazy val renewal: (SelfSigned, SelfSigned) = {
    val file = File.createTempFile("everyui-pinned", ".p12")
    file.delete()
    try {
      keytool("-genkeypair" :: pair(usual, "Home server"), file)
      val before = read(file)
      keytool("-selfcert" :: "-sigalg" :: "SHA256withECDSA" :: "-validity" :: "730" :: extended(usual), file)
      (before, read(file))
    }
    finally file.delete()
  }

  private val usual = List("san=ip:127.0.0.1", "eku=serverAuth")

  private def extended(extensions: List[String]): List[String] = extensions.flatMap(e => List("-ext", e))
  private def pair(extensions: List[String], name: String): List[String] = List("-keyalg", "EC", "-groupname",
    "secp256r1", "-sigalg", "SHA256withECDSA", "-dname", "CN=" + name, "-validity", "365") ::: extended(extensions)

  private def make(extensions: List[String] = usual, name: String = "Home server"): SelfSigned = {
    val file = File.createTempFile("everyui-pinned", ".p12")
    file.delete()
    try {
      keytool("-genkeypair" :: pair(extensions, name), file)
      read(file)
    }
    finally file.delete()
  }

  private def keytool(asked: List[String], file: File): Unit = {
    val tool = new File(new File(System.getProperty("java.home"), "bin"), "keytool").getPath
    val made = new ProcessBuilder((tool :: asked ::: List("-alias", "server", "-storetype", "PKCS12", "-keystore",
      file.getPath, "-storepass", password))*).redirectErrorStream(true).start()
    val said = new String(made.getInputStream.readAllBytes(), "UTF-8")
    if (made.waitFor() != 0) throw new IllegalStateException("keytool: " + said)
  }

  private def read(file: File): SelfSigned = {
    val store = KeyStore.getInstance("PKCS12")
    val in = new FileInputStream(file)
    try store.load(in, password.toCharArray) finally in.close()
    new SelfSigned(store)
  }
}
