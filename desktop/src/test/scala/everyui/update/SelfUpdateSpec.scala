package everyui.update

import everyui.async.Task
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An app that updates itself, as far as the desktop shows it: what is wrong with an update before anything is fetched
  * (`AppUpdate.problem`), what is kept of it as it was written, and the answers of a platform that has no such thing. */
class SelfUpdateSpec extends AnyWordSpec with Matchers {
  private val sha = "0123456789abcdef" * 4
  private def from(url: String): AppUpdate = AppUpdate(UpdateSource.FromAddress(url), 10L, sha)

  "An update" should {
    "come over https, or from this device itself" in {
      List("https://example.com/app.apk", "HTTPS://example.com", "http://127.0.0.1:8099/a.apk", "http://localhost/a",
        "http://[::1]:80/a").foreach(from(_).problem shouldBe None)
      List("http://example.com/a", "http://localhost.example.com/a", "http://127.0.0.1.example.com/a", "ftp://example.com/a",
        "example.com/a", "", "https:///a", "https://user:word@example.com/a", "http://127.0.0.1@example.com/a",
        "http://example.com\\@localhost/a").foreach(from(_).problem shouldBe Some(UpdateFailure.InsecureAddress))
    }
    "say how large it is and what its SHA-256 is, in either case" in {
      from("https://example.com").copy(size = 0L).problem shouldBe Some(UpdateFailure.WrongSize)
      List("", "abc", "g" * 64).foreach(s =>
        from("https://example.com").copy(sha256 = s).problem shouldBe Some(UpdateFailure.WrongHash))
      val upper = from("https://example.com").copy(sha256 = " " + sha.toUpperCase + "\n")
      upper.problem shouldBe None
      upper.hash shouldBe sha
    }
    "name its file" in {
      AppUpdate(UpdateSource.FromPath(""), 10L, sha).problem shouldBe Some(UpdateFailure.FileUnreadable)
      AppUpdate(UpdateSource.FromPath("/a.apk"), 10L, sha).problem shouldBe None
    }
  }

  "What is kept of an update" should {
    "be read as it was written, for every failure" in {
      import UpdateFailure.*
      val all = List(UpdateNotOffered, InsecureAddress, DownloadRefused(403), FileUnreadable, WrongSize, WrongHash,
        NotAnApp, OtherApp, NotNewer, OtherSigner, InstallNotAllowed, InstallNoRoom, InstallConflict, InstallBlocked,
        InstallAborted, InstallIncompatible, InstallInvalid, InstallFailed(8))
      all.foreach(f => UpdateFailure.read(UpdateFailure.written(f)) shouldBe Some(f))
      all.map(UpdateFailure.written).distinct.size shouldBe all.size
      List("", "nothing", "download:x", "other:1").foreach(UpdateFailure.read(_) shouldBe None)
    }
    "be read as it was written, for the version it was updated from" in {
      List(UpdatedFrom(1L, "1.0", 2L, "1.1", asked = true, returned = false),
        UpdatedFrom(1L << 40, "", 1L << 41, "", asked = false, returned = true))
        .foreach(u => UpdatedFrom.read(u.written) shouldBe Some(u))
      List("", "1\n2").foreach(UpdatedFrom.read(_) shouldBe None)
    }
  }

  "A platform that updates no app by itself" should {
    "say so, and do nothing" in {
      SelfUpdate.support shouldBe UpdateSupport.NoSelfUpdate(NoUpdateReason.OtherPlatform)
      SelfUpdate.offer(from("https://example.com/a")) shouldBe Some(UpdateFailure.UpdateNotOffered)
      SelfUpdate.install() shouldBe false
      SelfUpdate.state.get shouldBe UpdateState.NoUpdate
      SelfUpdate.updated shouldBe None
      SelfUpdate.failure shouldBe None
      var answer: Option[UpdateSupport] = None
      SelfUpdate.askLeave().flatMap(s => Task { answer = Some(s) }).start()
      answer shouldBe Some(UpdateSupport.NoSelfUpdate(NoUpdateReason.OtherPlatform))
    }
  }

  "A busy app" should {
    "be busy until everything that held it has let go, each once" in {
      val call = SelfUpdate.hold()
      val upload = SelfUpdate.hold()
      call()
      call()
      SelfUpdate.held shouldBe true
      upload()
      SelfUpdate.held shouldBe false
    }
  }
}
