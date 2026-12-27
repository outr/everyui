package everyui.network

import androidx.media3.common.C
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import everyui.network.OriginRefusal.{RefusedKey, RefusedOrigin, RefusedPath, RefusedRedirect, RefusedStatus,
  RefusedUnpinned}
import everyui.network.PinnedServer.{Answer, Asked, text}
import everyui.render.{HeldDataSource, MediaPatience, MediaSockets, SingleAsk}
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.{OkHttpClient, Request}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.{Failure, Success, Try}

/** A video on an origin held to a key, as its player asks for it (`PinnedMediaCalls`, which Media3's OkHttp source makes
  * its every request with): the playlist, its segments and its captions from that origin with its headers, and nothing
  * from any other; a refusal asked for once, told with its status and never asked again (`MediaPatience`); its sockets
  * the player's to close; and a video from anywhere else as it was. */
class PinnedMediaSpec extends AnyWordSpec with Matchers {
  private class Rig(answer: Asked => Answer) {
    val origins = new PinnedOrigins
    val server = new PinnedServer(SelfSigned.first, answer)
    val clients = new PinnedClients(origins)
    val sockets = new MediaSockets
    val refreshes = new AtomicInteger()
    private val ordinary = new OkHttpClient()
    private var players: List[PinnedMediaCalls] = Nil

    def pin(key: String = SelfSigned.first.key): Unit = origins @= List(PinnedOrigin(server.origin, List(key),
      headers = () => List("Authorization" -> "origin"), refreshed = answer => {
        refreshes.incrementAndGet()
        answer(Some(List("Authorization" -> "fresh")))
      }))

    def player(film: String, reaches: Option[String => Boolean] = None, retries: Boolean = true): PinnedMediaCalls = {
      val made = new PinnedMediaCalls(film, ordinary, clients, b => {
        b.socketFactory(sockets)
        if (!retries) SingleAsk.on(b)
        ()
      }, reaches)
      players = made :: players
      made
    }

    def close(): Unit = {
      players.foreach(_.close())
      clients.close()
      ordinary.dispatcher().executorService().shutdown()
      ordinary.connectionPool().evictAll()
      server.close()
    }
  }

  private def rig(answer: Asked => Answer)(test: Rig => Unit): Unit = {
    val r = new Rig(answer)
    try test(r) finally r.close()
  }

  // as Media3's source asks: the player's headers on the request itself
  private def ask(calls: PinnedMediaCalls, url: String, headers: (String, String)*): Try[String] = Try {
    val built = new Request.Builder().url(url)
    headers.foreach((k, v) => built.header(k, v))
    val response = calls.newCall(built.build()).execute()
    try response.body().string() finally response.close()
  }

  private def why(asked: Try[String]): Option[OriginRefusal] =
    asked.failed.toOption.flatMap(PinnedFailure.in).map(_.refusal)

  private val ok: Asked => Answer = a => text(200, a.path)

  "A video on a pinned origin" should {
    "have its playlist, segments and captions from it, with its headers and the video's own over them" in rig(ok) { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/film.m3u8")
      calls.pinned shouldBe true
      List("/film.m3u8", "/1.ts", "/film.vtt").foreach(p => ask(calls, r.server.origin + p) shouldBe Success(p))
      ask(calls, r.server.origin + "/2.ts", "authorization" -> "video") shouldBe Success("/2.ts")
      r.server.asked.map(_.headers.get("authorization")) shouldBe
        List(Some(List("origin")), Some(List("origin")), Some(List("origin")), Some(List("video")))
    }
    "have nothing from another origin, which is never asked, pinned itself or not" in {
      val other = new PinnedServer(SelfSigned.first, ok)
      try rig(ok) { r =>
        r.pin()
        val calls = r.player(r.server.origin + "/film.m3u8")
        List(other.origin + "/1.ts", "http://127.0.0.1:1/key", "https://example.invalid/film.vtt").foreach { url =>
          withClue(url)(why(ask(calls, url, "Authorization" -> "video")) shouldBe Some(RefusedOrigin))
        }
        r.origins @= PinnedOrigin(other.origin, List(SelfSigned.first.key)) :: r.origins.apply()
        why(ask(calls, other.origin + "/1.ts")) shouldBe Some(RefusedOrigin)
        other.asked shouldBe Nil
        r.server.asked shouldBe Nil
      }
      finally other.close()
    }
    "have a 403 or a 401 asked for once, told with its status, and the app's hook not asked" in rig { a =>
      if (a.path == "/1.ts") text(403, "over") else if (a.path == "/2.ts") text(401, "over") else ok(a)
    } { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/film.m3u8")
      ask(calls, r.server.origin + "/film.m3u8").isSuccess shouldBe true
      why(ask(calls, r.server.origin + "/1.ts")) shouldBe Some(RefusedStatus(403))
      why(ask(calls, r.server.origin + "/2.ts")) shouldBe Some(RefusedStatus(401))
      r.server.paths shouldBe List("/film.m3u8", "/1.ts", "/2.ts")
      r.refreshes.get shouldBe 0
    }
    "not follow a redirect" in rig(_ => Answer(302, headers = List("Location" -> "/elsewhere.ts"))) { r =>
      r.pin()
      why(ask(r.player(r.server.origin + "/film.mp4"), r.server.origin + "/film.mp4")) shouldBe Some(RefusedRedirect)
      r.server.paths shouldBe List("/film.mp4")
    }
    "be refused by another key, with nothing sent" in rig(ok) { r =>
      r.pin(SelfSigned.second.key)
      why(ask(r.player(r.server.origin + "/film.mp4"), r.server.origin + "/film.mp4")) shouldBe Some(RefusedKey)
      r.server.asked shouldBe Nil
    }
    "keep to its origin once that is no longer pinned, and so have nothing" in rig(ok) { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/film.m3u8")
      ask(calls, r.server.origin + "/film.m3u8").isSuccess shouldBe true
      r.origins @= Nil
      why(ask(calls, r.server.origin + "/1.ts")) shouldBe Some(RefusedUnpinned)
      r.server.paths shouldBe List("/film.m3u8")
    }
    "be on the player's own sockets, closed outright, a call's connection left alone" in rig(ok) { r =>
      r.pin()
      val url = r.server.origin + "/film.mp4"
      PinnedCall.send(r.clients.at(url).getOrElse(fail("not pinned")), HttpCall("GET", url)).sync().status shouldBe 200
      r.sockets.open shouldBe 0
      ask(r.player(url), url).isSuccess shouldBe true
      r.sockets.open shouldBe 1
      r.sockets.closeAll() shouldBe 1
      ask(r.player(url), url).isSuccess shouldBe true
    }
  }

  "A video kept to paths of its own" should {
    val session: String => Boolean = p => p == "/v1/s/1/index.m3u8" || p.startsWith("/v1/s/1/part")

    "ask for those, and for no other, which never reaches the server" in rig(ok) { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/v1/s/1/index.m3u8", Some(session))
      ask(calls, r.server.origin + "/v1/s/1/index.m3u8").isSuccess shouldBe true
      List("/v1/s/2/index.m3u8", "/v1/s/1/key", "/v1/s/1/captions.vtt", "/v1/s/1/index.m3u8?x=1",
        "/v1/s/1/part/../../2/part1.ts", "/v1/s/1/part/%2e%2e/key", "/").foreach { path =>
        withClue(path)(why(ask(calls, r.server.origin + path, "Authorization" -> "video")) shouldBe Some(RefusedPath))
      }
      ask(calls, r.server.origin + "/v1/s/1/part1.ts").isSuccess shouldBe true
      r.server.paths shouldBe List("/v1/s/1/index.m3u8", "/v1/s/1/part1.ts")
    }
    "be judged by the path and query sent, and by neither a user nor a fragment, which are not" in rig(ok) { r =>
      r.pin()
      var judged: List[String] = Nil
      val calls = r.player(r.server.origin + "/a.m3u8", Some(path => {
        judged = judged :+ path
        true
      }))
      ask(calls, r.server.origin.replace("https://", "https://user:word@") + "/x/../a%20b.ts?t=1#here").isSuccess shouldBe true
      judged shouldBe List("/a%20b.ts?t=1")
      r.server.paths shouldBe judged
      r.server.asked.flatMap(_.header("Authorization")) shouldBe Nil
    }
    "send the video's own headers alone, never the origin's" in rig(ok) { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/v1/s/1/index.m3u8", Some(session))
      ask(calls, r.server.origin + "/v1/s/1/index.m3u8").isSuccess shouldBe true
      ask(calls, r.server.origin + "/v1/s/1/part1.ts", "Authorization" -> "video").isSuccess shouldBe true
      r.server.asked.map(_.headers.get("authorization")) shouldBe List(None, Some(List("video")))
    }
    "have a redirect to one of them left where it is" in rig { _ =>
      Answer(302, headers = List("Location" -> "/v1/s/1/part2.ts"))
    } { r =>
      r.pin()
      val calls = r.player(r.server.origin + "/v1/s/1/index.m3u8", Some(session))
      why(ask(calls, r.server.origin + "/v1/s/1/part1.ts")) shouldBe Some(RefusedRedirect)
      r.server.paths shouldBe List("/v1/s/1/part1.ts")
    }
    "have nothing where the app fails to judge, and its words not said" in rig(ok) { r =>
      r.pin()
      val asked = ask(r.player(r.server.origin + "/a.m3u8", Some(_ => throw new IllegalStateException("secret"))),
        r.server.origin + "/a.m3u8")
      why(asked) shouldBe Some(RefusedPath)
      asked.failed.map(_.getMessage).getOrElse("") should not include "secret"
      r.server.asked shouldBe Nil
    }
    "hold captions on a pinned origin to them too, beside a film from elsewhere" in rig(ok) { r =>
      r.pin()
      val calls = r.player("https://example.invalid/film.m3u8", Some(session))
      why(ask(calls, r.server.origin + "/film.vtt")) shouldBe Some(RefusedPath)
      ask(calls, r.server.origin + "/v1/s/1/part.vtt").isSuccess shouldBe true
      r.server.asked.map(_.headers.get("authorization")) shouldBe List(None)
    }
  }

  "A video kept to paths, on a server that is not pinned" should {
    "ask nothing of it" in rig(ok) { r =>
      val calls = r.player(r.server.origin + "/v1/s/1/index.m3u8", Some(_ => true))
      why(ask(calls, r.server.origin + "/v1/s/1/index.m3u8")) shouldBe Some(RefusedUnpinned)
      r.server.paths shouldBe Nil
    }
  }

  "A video that asks once" should {
    // a kept connection that ends with no answer, the first time it is asked for /b
    def dropping(): Asked => Answer = {
      val asked = new AtomicInteger()
      a => if (a.path == "/b" && asked.incrementAndGet() == 1) throw new IllegalStateException("dropped") else ok(a)
    }
    "not ask again over another connection, as one is otherwise" in {
      rig(dropping()) { r =>
        r.pin()
        val calls = r.player(r.server.origin + "/a")
        ask(calls, r.server.origin + "/a").isSuccess shouldBe true
        ask(calls, r.server.origin + "/b").isSuccess shouldBe true
        r.server.paths shouldBe List("/a", "/b", "/b")
      }
      rig(dropping()) { r =>
        r.pin()
        val calls = r.player(r.server.origin + "/a", retries = false)
        ask(calls, r.server.origin + "/a").isSuccess shouldBe true
        ask(calls, r.server.origin + "/b").isFailure shouldBe true
        r.server.paths shouldBe List("/a", "/b")
      }
    }
    "not ask again at once because the server says to" in {
      val busy: Asked => Answer = _ => text(503, "busy", List("Retry-After" -> "0"))
      List(true -> 2, false -> 1).foreach { (retries, times) =>
        rig(busy) { r =>
          r.pin()
          ask(r.player(r.server.origin + "/a", retries = retries), r.server.origin + "/a") shouldBe Success("busy")
          r.server.paths shouldBe List.fill(times)("/a")
        }
      }
    }
  }

  "A video from anywhere else" should {
    "go on the player's own client, but for captions on a pinned origin" in rig(ok) { r =>
      r.pin()
      val calls = r.player("https://example.invalid/film.m3u8")
      calls.pinned shouldBe false
      ask(calls, r.server.origin + "/film.vtt") shouldBe Success("/film.vtt")
      val other = new PinnedServer(SelfSigned.first, ok)
      try {
        // the player's own trust, which has never heard of this certificate
        ask(calls, other.origin + "/1.ts") match {
          case Failure(t) => PinnedFailure.in(t) shouldBe None
          case other => fail(other.toString)
        }
        other.asked shouldBe Nil
      }
      finally other.close()
    }
  }

  "What a player does with a failure" should {
    def met(e: java.io.IOException): LoadErrorHandlingPolicy.LoadErrorInfo =
      new LoadErrorHandlingPolicy.LoadErrorInfo(null, null, e, 1)
    val patience = new MediaPatience(() => 6)
    val several = new LoadErrorHandlingPolicy.FallbackOptions(2, 0, 3, 0)

    "be nothing more, for a pinned origin's refusal, however Media3 wraps it" in {
      List(RefusedStatus(403), RefusedStatus(401), RefusedKey, RefusedRedirect, RefusedOrigin).foreach { refusal =>
        val failure = new PinnedFailure(refusal, "https://192.168.1.20:8443")
        val wrapped = new java.io.IOException(new java.util.concurrent.ExecutionException(failure))
        patience.getRetryDelayMsFor(met(wrapped)) shouldBe C.TIME_UNSET
        patience.getFallbackSelectionFor(several, met(wrapped)) shouldBe null
      }
      new PinnedFailure(RefusedStatus(403), "https://192.168.1.20:8443").getMessage should include("403")
    }
    "be nothing more for any failure, of a source that asks once" in {
      val once = new MediaPatience(() => 6, again = false)
      val reset = met(new java.io.IOException("reset"))
      once.getRetryDelayMsFor(reset) shouldBe C.TIME_UNSET
      once.getFallbackSelectionFor(several, reset) shouldBe null
      once.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA) shouldBe 0
    }
    "be to ask again, for any other" in {
      patience.getRetryDelayMsFor(met(new java.io.IOException("reset"))) shouldBe 0L
      patience.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA) shouldBe 6
    }
  }

  "What a pinned video may read from the device" should {
    "be a part written into its address, and the app's own caption files" in {
      val captions = List("file:///data/user/0/app/files/film.srt", "https://192.168.1.20:8443/film.vtt")
      HeldDataSource.onDevice("data:text/plain;base64,AAAA", Nil) shouldBe true
      HeldDataSource.onDevice("file:///data/user/0/app/files/film.srt", captions) shouldBe true
      HeldDataSource.onDevice("https://192.168.1.20:8443/film.vtt", captions) shouldBe false
      List("file:///data/user/0/app/files/secrets", "content://contacts/1", "asset:///a", "/etc/hosts",
        "rtmp://example.com/a", "https://example.com/a").foreach { address =>
        withClue(address)(HeldDataSource.onDevice(address, captions) shouldBe false)
      }
    }
  }
}
