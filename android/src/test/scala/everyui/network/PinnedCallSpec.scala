package everyui.network

import everyui.network.OriginRefusal.{RefusedHeaders, RefusedKey, RefusedRedirect, RefusedStatus}
import everyui.network.PinnedServer.{Answer, Asked, text}
import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.{AtomicInteger, AtomicReference}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.{Failure, Success, Try}

/** Calls and pictures to an origin held to a key (`Network.origins`), against a server of the spec's own with a
  * certificate it signed itself: taken by its key alone, refused by any other with nothing sent; its headers read for
  * each request and gone to no other origin; a redirect left where it is; a 401 asked again once with what the app
  * answers, the app asked once for as many as meet it; a key changed; and nobody else's trust touched. */
class PinnedCallSpec extends AnyWordSpec with Matchers {
  private class Rig(answer: Asked => Answer, patience: Long = 20000L) {
    val origins = new PinnedOrigins
    val server = new PinnedServer(SelfSigned.first, answer)
    val clients = new PinnedClients(origins, patience)
    def url(path: String): String = server.origin + path

    def pin(keys: List[String] = List(SelfSigned.first.key), headers: () => List[(String, String)] = () => Nil,
            refreshed: (Option[List[(String, String)]] => Unit) => Unit = answer => answer(None)): Unit =
      origins @= List(PinnedOrigin(server.origin, keys, headers, refreshed))

    def call(asked: HttpCall): Try[HttpResult] =
      PinnedCall.send(clients.at(asked.url).getOrElse(fail("not pinned: " + asked.url)), asked).attempt.sync()
    def get(path: String): Try[HttpResult] = call(HttpCall("GET", url(path)))
  }

  private def rig(answer: Asked => Answer, patience: Long = 20000L)(test: Rig => Unit): Unit = {
    val r = new Rig(answer, patience)
    try test(r)
    finally {
      r.clients.close()
      r.server.close()
    }
  }

  private val ok: Asked => Answer = _ => text(200, "ok")

  "A server at a pinned origin" should {
    "be taken by its key, its certificate its own and for another name" in rig(ok) { r =>
      r.pin()
      r.get("/a").map(_.body) shouldBe Success("ok")
      PinnedTrust.key(SelfSigned.first.certificate) shouldBe SelfSigned.first.key
    }
    "be taken by any of its keys, as one is brought in for another" in rig(ok) { r =>
      r.pin(List(SelfSigned.second.key, SelfSigned.first.key))
      r.get("/a").map(_.status) shouldBe Success(200)
    }
    "be refused by another key, told apart, with nothing sent to it" in rig(ok) { r =>
      r.pin(List(SelfSigned.second.key), headers = () => List("Authorization" -> "secret"))
      r.get("/a") shouldBe Failure(PinMismatch(r.server.origin))
      r.server.asked shouldBe Nil
    }
    "be refused with no key, or one that cannot be read" in rig(ok) { r =>
      List(Nil, List("nonsense"), List(SelfSigned.first.key, "nonsense")).foreach { keys =>
        r.pin(keys)
        r.get("/a") shouldBe Failure(PinMismatch(r.server.origin))
      }
      r.server.asked shouldBe Nil
    }
    "not be taken for a wrong key where it cannot be reached" in rig(ok) { r =>
      r.pin()
      r.server.close()
      r.get("/a") match {
        case Failure(_: PinMismatch) => fail("told as a wrong key")
        case Failure(_: java.io.IOException) => ()
        case other => fail(other.toString)
      }
    }
    "be held to the keys as they are set again, on no connection made under the old" in rig(ok) { r =>
      r.pin()
      r.get("/a").isSuccess shouldBe true
      r.pin(List(SelfSigned.second.key))
      r.get("/b") shouldBe Failure(PinMismatch(r.server.origin))
      r.server.paths shouldBe List("/a")
      r.pin()
      r.get("/c").isSuccess shouldBe true
    }
  }

  "The origin's headers" should {
    "go with each request, read afresh, over TLS to it alone" in {
      val reads = new AtomicInteger()
      rig(ok) { r =>
        r.pin(headers = () => List("Authorization" -> ("token " + reads.incrementAndGet().toString)))
        r.get("/a")
        r.get("/b")
        r.server.asked.flatMap(_.header("Authorization")) shouldBe List("token 1", "token 2")
      }
    }
    "give way to one the call names itself, whatever its case" in rig(ok) { r =>
      r.pin(headers = () => List("Authorization" -> "origin", "X-Other" -> "origin"))
      r.call(HttpCall("GET", r.url("/a"), headers = List("authorization" -> "call")))
      r.server.asked.map(a => (a.headers.get("authorization"), a.header("X-Other"))) shouldBe
        List((Some(List("call")), Some("origin")))
    }
    "never be said where they cannot be sent" in rig(ok) { r =>
      r.pin(headers = () => List("X-Token" -> "secret\n"))
      r.get("/a") match {
        case Failure(f: PinnedFailure) =>
          f.refusal shouldBe RefusedHeaders
          f.getMessage should include("X-Token")
          f.getMessage should not include "secret"
        case other => fail(other.toString)
      }
      r.pin(headers = () => throw new IllegalStateException("secret"))
      r.get("/a").failed.map(_.getMessage).getOrElse("") should not include "secret"
      r.server.asked shouldBe Nil
    }
  }

  "A call" should {
    "have its method, body, type, agent and bytes, as any" in rig(a => Answer(200, a.body)) { r =>
      r.pin()
      val sent = Array[Byte](0, 1, 2, -1)
      val back = r.call(HttpCall("PUT", r.url("/a"), bodyBytes = Some(sent), contentType = "application/x-own",
        binary = true, timeout = 30.0))
      back.toOption.flatMap(_.bytes).map(_.toList) shouldBe Some(sent.toList)
      r.call(HttpCall("POST", r.url("/b"), body = Some("{}"))).map(_.body) shouldBe Success("{}")
      r.call(HttpCall.multipart(r.url("/c"), List(FormPart.text("name", "value")))).map(_.body.contains("value")) shouldBe
        Success(true)
      r.call(HttpCall("POST", r.url("/d"))).map(_.status) shouldBe Success(200)
      r.server.asked.map(_.method) shouldBe List("PUT", "POST", "POST", "POST")
      r.server.asked.head.header("Content-Type") shouldBe Some("application/x-own")
      r.server.asked(1).header("Content-Type").exists(_.startsWith("application/json")) shouldBe true
      r.server.asked(2).header("Content-Type").exists(_.startsWith("multipart/form-data; boundary=")) shouldBe true
      r.server.asked.foreach(_.header("User-Agent") shouldBe Some(UserAgent()))
    }
    "have a redirect for its answer, and not follow it" in {
      val other = new PinnedServer(SelfSigned.first, ok)
      try rig(_ => Answer(302, headers = List("Location" -> (other.origin + "/there")))) { r =>
        r.pin(headers = () => List("Authorization" -> "secret"))
        val back = r.get("/a")
        back.map(_.status) shouldBe Success(302)
        back.toOption.flatMap(_.header("Location")) shouldBe Some(other.origin + "/there")
        r.server.paths shouldBe List("/a")
        other.asked shouldBe Nil
      }
      finally other.close()
    }
    "go through Network by the app's own origins" in rig(ok) { r =>
      try {
        Network.pins shouldBe true
        Network.origins @= List(PinnedOrigin(r.server.origin, List(SelfSigned.first.key),
          headers = () => List("Authorization" -> "app")))
        Network.get(r.url("/a")).attempt.sync().map(_.body) shouldBe Success("ok")
        r.server.asked.flatMap(_.header("Authorization")) shouldBe List("app")
      }
      finally {
        Network.origins @= Nil
        PinnedClients.app.close()
      }
    }
  }

  "A 401" should {
    val guarded: Asked => Answer = a => if (a.header("Authorization").contains("fresh")) text(200, "in") else text(401, "no")

    "have the app asked once, and the request once more with what it answers" in rig(guarded) { r =>
      val asked = new AtomicInteger()
      r.pin(headers = () => List("Authorization" -> "stale"), refreshed = answer => {
        asked.incrementAndGet()
        answer(Some(List("Authorization" -> "fresh")))
      })
      r.get("/a").map(_.body) shouldBe Success("in")
      asked.get shouldBe 1
      r.server.asked.flatMap(_.header("Authorization")) shouldBe List("stale", "fresh")
    }
    "stand where the request is refused again" in rig(_ => text(401, "no")) { r =>
      val asked = new AtomicInteger()
      r.pin(refreshed = answer => {
        asked.incrementAndGet()
        answer(Some(List("Authorization" -> "fresh")))
      })
      r.get("/a").map(a => (a.status, a.body)) shouldBe Success((401, "no"))
      asked.get shouldBe 1
      r.server.paths shouldBe List("/a", "/a")
    }
    "stand, the request not sent again, where the app has no new headers" in rig(guarded) { r =>
      val asked = new AtomicInteger()
      r.pin(refreshed = answer => {
        asked.incrementAndGet()
        answer(None)
      })
      r.get("/a").map(a => (a.status, a.body)) shouldBe Success((401, "no"))
      asked.get shouldBe 1
      r.server.paths shouldBe List("/a")
    }
    "stand where the app fails, or never answers" in rig(guarded, patience = 50L) { r =>
      r.pin(refreshed = _ => throw new IllegalStateException("no"))
      r.get("/a").map(_.status) shouldBe Success(401)
      r.pin(refreshed = _ => ())
      r.get("/b").map(_.status) shouldBe Success(401)
      r.server.paths shouldBe List("/a", "/b")
    }
    "have the app asked once for all that meet it together" in {
      val together = 4
      val refused = new CountDownLatch(together)
      val asked = new AtomicInteger()
      rig { a =>
        val answer = guarded(a)
        if (answer.status == 401) refused.countDown()
        answer
      } { r =>
        r.pin(headers = () => List("Authorization" -> "stale"), refreshed = answer => {
          asked.incrementAndGet()
          // not before each has been refused
          refused.await(30L, TimeUnit.SECONDS)
          answer(Some(List("Authorization" -> "fresh")))
        })
        val got = new AtomicReference[List[Try[HttpResult]]](Nil)
        val callers = (0 until together).toList.map { i =>
          new Thread(() => {
            val back = r.get("/" + i.toString)
            got.updateAndGet(all => back :: all)
            ()
          })
        }
        callers.foreach(_.start())
        callers.foreach(_.join())
        got.get.map(_.map(_.status)) shouldBe List.fill(together)(Success(200))
        asked.get shouldBe 1
        r.server.asked.size shouldBe together * 2
      }
    }
  }

  "A picture's file" should {
    "come from a pinned origin with its headers" in rig(_ => Answer(200, Array[Byte](1, 2, 3))) { r =>
      r.pin(headers = () => List("Authorization" -> "secret"))
      val answer = PinnedFetch.good(r.url("/a.png"), clients = r.clients)
      try answer.map(_.body().bytes().toList) shouldBe Some(List[Byte](1, 2, 3))
      finally answer.foreach(_.close())
      r.server.asked.flatMap(_.header("Authorization")) shouldBe List("secret")
    }
    "fail with why: a wrong key, a redirect, a status" in rig { a =>
      if (a.path == "/moved") Answer(301, headers = List("Location" -> "/a.png")) else text(401, "no")
    } { r =>
      def why(path: String): Option[OriginRefusal] =
        Try(PinnedFetch.good(r.url(path), clients = r.clients)).failed.toOption.flatMap(PinnedFailure.in).map(_.refusal)
      r.pin()
      why("/moved") shouldBe Some(RefusedRedirect)
      why("/a.png") shouldBe Some(RefusedStatus(401))
      r.server.paths shouldBe List("/moved", "/a.png")
      r.pin(List(SelfSigned.second.key))
      why("/a.png") shouldBe Some(RefusedKey)
      r.server.asked.size shouldBe 2
    }
    "be the caller's to fetch from anywhere else" in rig(ok) { r =>
      r.pin()
      PinnedFetch.good("https://example.com/a.png", clients = r.clients) shouldBe None
      PinnedFetch.good("/images/a.png", clients = r.clients) shouldBe None
    }
  }

  "Every other server" should {
    "be trusted as ever: one of the same key at another origin is refused" in {
      val other = new PinnedServer(SelfSigned.first, ok)
      try rig(ok) { r =>
        r.pin()
        r.get("/a").isSuccess shouldBe true
        r.clients.at(other.origin + "/a") shouldBe None
        val connection = new java.net.URI(other.origin + "/a").toURL.openConnection()
        a[javax.net.ssl.SSLException] should be thrownBy connection.getInputStream
        other.asked shouldBe Nil
      }
      finally other.close()
    }
  }
}
