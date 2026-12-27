package everyui.network

import everyui.network.OriginRefusal.{RefusedChanged, RefusedStatus}
import everyui.network.PinnedServer.{Answer, Asked, text}
import java.util.concurrent.atomic.AtomicReference
import okhttp3.{OkHttpClient, Request}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.{Success, Try}

/** A video that is one file on a pinned origin, opened and sought in (`PinnedVersion`): every part of the version its
  * first answer was, or the end of the source with none of the part handed on. */
class PinnedVersionSpec extends AnyWordSpec with Matchers {
  private val one = "\"one\""
  private val two = "\"two\""

  /** A server of one file: its ETag and its bytes as they are now, answered as RFC 9110 has it; or, while there is one,
    * `instead`. */
  private class Rig(tag: String, scoped: Boolean) {
    val file = new AtomicReference[(String, String)]((tag, "abcdef"))
    val instead = new AtomicReference[Option[Answer]](None)
    val origins = new PinnedOrigins
    val server = new PinnedServer(SelfSigned.first, a => instead.get.getOrElse(served(a)))
    val clients = new PinnedClients(origins)
    val film: String = server.origin + "/film.mp4"
    private val ordinary = new OkHttpClient()
    origins @= List(PinnedOrigin(server.origin, List(SelfSigned.first.key)))
    private val calls = new PinnedMediaCalls(film, ordinary, clients, _ => (),
      if (scoped) Some(_ => true) else None, progressive = true)

    private def served(a: Asked): Answer = {
      val (now, words) = file.get
      val tagged = if (now.isEmpty) Nil else List("ETag" -> now)
      if (a.header("If-Match").exists(_ != now)) Answer(412)
      else a.header("Range") match {
        case Some(range) =>
          val from = range.stripPrefix("bytes=").takeWhile(_ != '-').toInt
          if (from >= words.length) Answer(416, headers = List("Content-Range" -> ("bytes */" + words.length.toString)))
          else text(206, words.drop(from), tagged :+
            ("Content-Range" -> s"bytes $from-${words.length - 1}/${words.length}"))
        case None => text(200, words, tagged)
      }
    }

    // as Media3's source asks: from `from`, saying no Range for the whole of it
    def open(from: Int = 0, url: String = film): Try[String] = Try {
      val built = new Request.Builder().url(url).header("Accept-Encoding", "identity")
      if (from > 0) built.header("Range", "bytes=" + from.toString + "-")
      val response = calls.newCall(built.build()).execute()
      try response.body().string() finally response.close()
    }

    def close(): Unit = {
      calls.close()
      clients.close()
      ordinary.dispatcher().executorService().shutdown()
      server.close()
    }
  }

  private def rig(tag: String = one, scoped: Boolean = false)(test: Rig => Unit): Unit = {
    val r = new Rig(tag, scoped)
    try test(r) finally r.close()
  }

  private def why(asked: Try[String]): Option[OriginRefusal] =
    asked.failed.toOption.flatMap(PinnedFailure.in).map(_.refusal)

  private def part(words: String, range: String, tag: String = one): Answer =
    text(206, words, List("ETag" -> tag, "Content-Range" -> range))

  "A pinned file" should {
    "go on in the version it began with, asked for by its ETag" in rig() { r =>
      r.open() shouldBe Success("abcdef")
      r.open(3) shouldBe Success("def")
      r.open() shouldBe Success("abcdef")
      r.server.asked.map(a => (a.header("Range"), a.header("If-Match"))) shouldBe
        List((None, None), (Some("bytes=3-"), Some(one)), (None, Some(one)))
    }
    "take its version from a part, where it is opened part of the way in" in rig() { r =>
      r.open(2) shouldBe Success("cdef")
      r.file.set((two, "ABCDEF"))
      why(r.open()) shouldBe Some(RefusedChanged)
    }
    "be over once it has changed, and not be asked for again though it changes back" in rig() { r =>
      r.open().isSuccess shouldBe true
      r.file.set((two, "ABCDEF"))
      why(r.open(3)) shouldBe Some(RefusedChanged)
      r.file.set((one, "abcdef"))
      why(r.open(3)) shouldBe Some(RefusedChanged)
      r.server.asked.size shouldBe 2
    }
    "have nothing of an answer that is not the part asked for, whatever the server makes of the ETag" in {
      List(
        "the whole of another version" -> text(200, "ABCDEF", List("ETag" -> two)),
        "the whole file, not saying which" -> text(200, "abcdef", Nil),
        "another version" -> part("DEF", "bytes 3-5/6", two),
        "a weak ETag" -> part("def", "bytes 3-5/6", "W/" + one),
        "no ETag" -> text(206, "def", List("Content-Range" -> "bytes 3-5/6")),
        "another place" -> part("cde", "bytes 2-4/6"),
        "another length" -> part("def", "bytes 3-5/7"),
        "a length not known" -> part("def", "bytes 3-5/*"),
        "no Content-Range" -> text(206, "def", List("ETag" -> one)),
        "a 412" -> Answer(412)
      ).foreach { (what, answer) =>
        withClue(what)(rig() { r =>
          r.open().isSuccess shouldBe true
          r.instead.set(Some(answer))
          why(r.open(3)) shouldBe Some(RefusedChanged)
          r.server.asked.size shouldBe 2
        })
      }
    }
    "have a first part from another place refused" in rig() { r =>
      r.instead.set(Some(part("bcdef", "bytes 1-5/6")))
      why(r.open(3)) shouldBe Some(RefusedChanged)
    }
    "fail as any other where the server fails, or its session is over, and end where it ends" in rig() { r =>
      r.open().isSuccess shouldBe true
      r.open(6) shouldBe Success("")
      r.instead.set(Some(text(500, "no")))
      r.open(3) shouldBe Success("no")
      r.instead.set(None)
      r.open(3) shouldBe Success("def")
      r.instead.set(Some(text(403, "over")))
      why(r.open(3)) shouldBe Some(RefusedStatus(403))
    }
    "leave what is beside it as it was" in rig() { r =>
      val beside = r.server.origin + "/film.vtt"
      r.open().isSuccess shouldBe true
      r.open(url = beside).isSuccess shouldBe true
      r.file.set((two, "ABCDEF"))
      r.open(url = beside) shouldBe Success("ABCDEF")
      r.server.asked.flatMap(_.header("If-Match")) shouldBe Nil
    }
  }

  "A pinned file with no strong ETag" should {
    "be asked for as ever" in List("", "W/" + one).foreach { tag =>
      withClue(tag)(rig(tag) { r =>
        r.open() shouldBe Success("abcdef")
        r.open(3) shouldBe Success("def")
        r.server.asked.flatMap(_.header("If-Match")) shouldBe Nil
      })
    }
    "be asked for once by a source kept to paths of its own" in List("", "W/" + one).foreach { tag =>
      withClue(tag)(rig(tag, scoped = true) { r =>
        r.open() shouldBe Success("abcdef")
        why(r.open(3)) shouldBe Some(RefusedChanged)
        r.server.asked.size shouldBe 1
      })
    }
  }
}
