package everyui.network

import everyui.network.LeafProblem.{LeafExpired, LeafNotServer, LeafNotYetValid, LeafWrongAddress}
import everyui.network.OriginRefusal.{RefusedCertificate, RefusedKey}
import everyui.network.PinnedServer.{Answer, Asked, text}
import java.lang.reflect.{InvocationHandler, Method, Proxy}
import java.security.cert.{Certificate, CertificateException, X509Certificate}
import java.util.concurrent.atomic.{AtomicInteger, AtomicLong}
import javax.net.ssl.{SSLSession, SSLSocket}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.{Failure, Success, Try}

/** An origin held to more than its key (`PinnedOrigin.strict`): its certificate's dates, address and use, asked alike at
  * a handshake and of a session taken up again, and again for each request; nothing sent to one refused, and it not
  * asked twice; a renewed certificate of the same key taken; and an origin that is not strict as it was. */
class PinnedStrictSpec extends AnyWordSpec with Matchers {
  private class Rig(held: SelfSigned) {
    val time = new AtomicLong(System.currentTimeMillis())
    val origins = new PinnedOrigins
    val clients = new PinnedClients(origins, clock = () => time.get)
    private val ok: Asked => Answer = _ => text(200, "ok")
    private var servers: List[PinnedServer] = List(new PinnedServer(held, ok))
    def server: PinnedServer = servers.head

    /** The server started again at its own address with `next`'s certificate. */
    def restart(next: SelfSigned): Unit = {
      val port = java.net.URI.create(server.origin).getPort
      server.close()
      servers = new PinnedServer(next, ok, port) :: servers
    }

    def pin(strict: Boolean = true): Unit = origins @= List(PinnedOrigin(server.origin, List(held.key),
      headers = () => List("Authorization" -> "secret"), strict = strict))

    def get(path: String): Try[HttpResult] = {
      val url = server.origin + path
      PinnedCall.send(clients.at(url).getOrElse(fail("not pinned")), HttpCall("GET", url)).attempt.sync()
    }

    def refused(why: LeafProblem): Try[HttpResult] = Failure(CertificateRefused(server.origin, why))

    def close(): Unit = {
      clients.close()
      servers.foreach(_.close())
    }
  }

  private def rig(held: SelfSigned)(test: Rig => Unit): Unit = {
    val r = new Rig(held)
    try test(r) finally r.close()
  }

  private val years = 1000L * 60L * 60L * 24L * 366L * 3L

  // a session taken up again, of which nothing is asked but whose it is
  private def session(certificate: X509Certificate): SSLSession = Proxy.newProxyInstance(getClass.getClassLoader,
    Array[Class[?]](classOf[SSLSession]), new InvocationHandler {
      override def invoke(on: Object, method: Method, args: Array[Object]): Object = method.getName match {
        case "getPeerCertificates" => Array[Certificate](certificate)
        case other => throw new UnsupportedOperationException(other)
      }
    }).asInstanceOf[SSLSession]

  // of the certificates refused at an address, what is wrong; the one of another key is not among them
  private val problems: Map[String, LeafProblem] = Map("dual" -> LeafWrongAddress, "ipv6" -> LeafWrongAddress,
    "wrong-ip" -> LeafWrongAddress, "no-san" -> LeafWrongAddress, "dns-only" -> LeafWrongAddress,
    "expired" -> LeafExpired, "future" -> LeafNotYetValid, "ca" -> LeafNotServer, "client-only" -> LeafNotServer)

  "A strict origin's trust" should {
    StrictCases.rows.foreach { row =>
      val verdict = if (row.taken) "take" else "refuse"
      (verdict + " the certificate \"" + row.leaf + "\" at " + row.host + ", at a handshake and in a session") in {
        val certificate = StrictCases.certificate(row.leaf)
        val address = OriginAddress.of(row.origin).getOrElse(fail("no origin"))
        val trust = new PinnedTrust(List(StrictCases.key),
          Some(new StrictLeaf(address, () => System.currentTimeMillis())))
        Try(trust.checkServerTrusted(Array(certificate), "ECDHE_ECDSA")).isSuccess shouldBe row.taken
        trust.verify(row.host, session(certificate)) shouldBe row.taken
        trust.refusal(Array(certificate)).map(_.problem) shouldBe (if (row.taken) None else Some(problems.get(row.leaf)))
        // held to its key alone, only another key is refused
        new PinnedTrust(List(StrictCases.key)).verify(row.host, session(certificate)) shouldBe (row.leaf != "rotated")
      }
    }
    "take one that says nothing of its use, and one of no BasicConstraints" in {
      val plain = SelfSigned.of(List("san=ip:127.0.0.1")).certificate
      plain.getExtendedKeyUsage shouldBe null
      plain.getBasicConstraints shouldBe -1
      new StrictLeaf("https://127.0.0.1:443", () => System.currentTimeMillis()).problem(plain) shouldBe None
    }
    "refuse a session whose certificate has since run out" in {
      val time = new AtomicLong(System.currentTimeMillis())
      val held = SelfSigned.first
      val trust = new PinnedTrust(List(held.key), Some(new StrictLeaf("https://127.0.0.1:443", () => time.get)))
      trust.verify("127.0.0.1", session(held.certificate)) shouldBe true
      time.addAndGet(years)
      trust.verify("127.0.0.1", session(held.certificate)) shouldBe false
      a[CertificateException] should be thrownBy trust.checkServerTrusted(Array(held.certificate), "ECDHE_ECDSA")
    }
  }

  "A strict origin" should {
    "be asked with its headers while its certificate holds" in rig(SelfSigned.first) { r =>
      r.pin()
      r.get("/a").map(_.body) shouldBe Success("ok")
      r.get("/b").map(_.body) shouldBe Success("ok")
      r.server.asked.flatMap(_.header("Authorization")) shouldBe List("secret", "secret")
    }
    "be refused, told why, with nothing sent" in rig(SelfSigned.of(List("san=dns:localhost", "eku=serverAuth"),
      name = "127.0.0.1")) { r =>
      r.pin()
      r.get("/a") shouldBe r.refused(LeafWrongAddress)
      Try(PinnedFetch.good(r.server.origin + "/a.png", clients = r.clients)).failed.toOption
        .flatMap(PinnedFailure.in).map(_.refusal) shouldBe Some(RefusedCertificate(LeafWrongAddress))
      r.server.asked shouldBe Nil
      r.pin(strict = false)
      r.get("/a").map(_.status) shouldBe Success(200)
    }
    "be refused for its key before anything else" in rig(SelfSigned.first) { r =>
      r.origins @= List(PinnedOrigin(r.server.origin, List(SelfSigned.second.key), strict = true))
      r.time.addAndGet(years)
      r.get("/a") shouldBe Failure(PinMismatch(r.server.origin))
      r.server.asked shouldBe Nil
    }
    "be refused at a new connection by a clock behind its dates or past them" in rig(SelfSigned.first) { r =>
      r.pin()
      r.time.addAndGet(-years)
      r.get("/a") shouldBe r.refused(LeafNotYetValid)
      r.time.addAndGet(2 * years)
      r.get("/a") shouldBe r.refused(LeafExpired)
      r.server.asked shouldBe Nil
    }
    "be refused on a connection it already has, once its certificate has run out" in rig(SelfSigned.first) { r =>
      r.pin()
      r.get("/a").isSuccess shouldBe true
      r.time.addAndGet(years)
      r.get("/b") shouldBe r.refused(LeafExpired)
      r.get("/c") shouldBe r.refused(LeafExpired)
      r.server.paths shouldBe List("/a")
      r.time.addAndGet(-years)
      r.get("/d").isSuccess shouldBe true
    }
    "be taken with a renewed certificate of the same key" in {
      val (before, after) = SelfSigned.renewal
      after.key shouldBe before.key
      after.certificate.getSerialNumber should not be before.certificate.getSerialNumber
      rig(before) { r =>
        r.pin()
        r.get("/a").isSuccess shouldBe true
        // past the first one's year, within the second's two
        r.time.addAndGet(1000L * 60L * 60L * 24L * 500L)
        r.get("/b") shouldBe r.refused(LeafExpired)
        r.restart(after)
        r.get("/c").map(_.body) shouldBe Success("ok")
        r.server.paths shouldBe List("/c")
      }
    }
    "take up no TLS session again" in rig(SelfSigned.first) { r =>
      val asked = new AtomicInteger()
      val trust = new PinnedTrust(List(SelfSigned.first.key)) {
        override def checkServerTrusted(chain: Array[X509Certificate], auth: String): Unit = {
          asked.incrementAndGet()
          super.checkServerTrusted(chain, auth)
        }
      }
      val sockets = new StrictSockets(trust)
      val port = java.net.URI.create(r.server.origin).getPort
      (1 to 3).foreach { _ =>
        val socket = sockets.createSocket("127.0.0.1", port).asInstanceOf[SSLSocket]
        try {
          socket.startHandshake()
          // an answer read, so whatever session the server gives is had
          socket.getOutputStream.write("GET /a HTTP/1.1\r\nHost: a\r\nConnection: close\r\n\r\n".getBytes("UTF-8"))
          socket.getInputStream.readAllBytes().nonEmpty shouldBe true
        }
        finally socket.close()
      }
      asked.get shouldBe 3
    }
    "open each socket on a connection of its own" in rig(SelfSigned.first) { r =>
      r.pin()
      val client = r.clients.at(r.server.origin).getOrElse(fail("not pinned"))
      client.sockets.connectionPool() should not be theSameInstanceAs(client.calls.connectionPool())
      r.pin(strict = false)
      val loose = r.clients.at(r.server.origin).getOrElse(fail("not pinned"))
      loose.sockets should be theSameInstanceAs loose.calls
    }
    "be at an IP address" in {
      val origins = new PinnedOrigins
      an[IllegalArgumentException] should be thrownBy {
        origins @= List(PinnedOrigin("https://home.example:8443", List(SelfSigned.first.key), strict = true))
      }
      origins @= List(PinnedOrigin("https://[FD00::1]:8443", List(SelfSigned.first.key), strict = true))
      origins().size shouldBe 1
    }
  }

  "An address" should {
    "be an IP address only where it is written as one" in {
      List("192.168.1.20", "0.0.0.0", "255.255.255.255").foreach(a => OriginAddress.ip(a) shouldBe Some(a))
      List("", "192.168.1", "192.168.1.20.1", "192.168.1.256", "192.168.01.20", "192.168.1.", "a.b.c.d", "1..2.3")
        .foreach(a => OriginAddress.ip(a) shouldBe None)
      OriginAddress.ip("FD00::1") shouldBe Some("fd00:0:0:0:0:0:0:1")
      OriginAddress.ip("fd00:0:0:0:0:0:0:1") shouldBe OriginAddress.ip("fd00::1")
      OriginAddress.ip("fe80::1%eth0") shouldBe None
      OriginAddress.literal("https://192.168.1.20") shouldBe Some("192.168.1.20")
      OriginAddress.literal("https://[fd00::1]:8443") shouldBe OriginAddress.ip("fd00::1")
      OriginAddress.literal("https://home.example") shouldBe None
    }
  }
}
