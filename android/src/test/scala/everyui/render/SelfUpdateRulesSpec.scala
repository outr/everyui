package everyui.render

import everyui.update.UpdateFailure
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What an app that updates itself decides (`SelfUpdateRules`): whose it is to update, whether a file is an update of it,
  * what a server's answer and Android's mean, and where Android may install it with no question asked. */
class SelfUpdateRulesSpec extends AnyWordSpec with Matchers {
  import SelfUpdateRules.*

  private val self = "com.example.app"
  private val installed = UpdateFacts(self, 7L, "1.7", 24, 36, UpdateSigners(Set("a")))
  private val newer = installed.copy(code = 8L, name = "1.8")

  "A copy of the app" should {
    "be a store's where one installed it, said it did, or owns its updates" in {
      store(self, Some("com.android.vending"), None, 0) shouldBe Some("com.android.vending")
      store(self, Some("com.example.shop"), None, storeSource) shouldBe Some("com.example.shop")
      store(self, None, Some("com.example.shop"), 0) shouldBe Some("com.example.shop")
      store(self, Some(self), Some("com.android.vending"), 0) shouldBe Some("com.android.vending")
    }
    "be nobody's where adb, the system's installer or the app itself installed it" in {
      store(self, None, None, 0) shouldBe None
      store(self, Some(""), Some(""), 0) shouldBe None
      store(self, Some("com.google.android.packageinstaller"), None, 3) shouldBe None
      store(self, Some(self), Some(self), storeSource) shouldBe None
    }
  }

  "A file" should {
    "be an update where it is this app, newer and signed the same" in {
      refused(installed, Some(newer), 36) shouldBe None
    }
    "be refused where it is no app, another, no newer, or needs a later Android" in {
      refused(installed, None, 36) shouldBe Some(UpdateFailure.NotAnApp)
      refused(installed, Some(newer.copy(pkg = "com.example.other")), 36) shouldBe Some(UpdateFailure.OtherApp)
      refused(installed, Some(installed), 36) shouldBe Some(UpdateFailure.NotNewer)
      refused(installed, Some(newer.copy(code = 6L)), 36) shouldBe Some(UpdateFailure.NotNewer)
      refused(installed, Some(newer.copy(minSdk = 37)), 36) shouldBe Some(UpdateFailure.InstallIncompatible)
    }
    "be refused where someone else signed it, or its signers could not be read" in {
      def signed(by: UpdateSigners): Option[UpdateFailure] = refused(installed, Some(newer.copy(signers = by)), 36)
      signed(UpdateSigners(Set("b"))) shouldBe Some(UpdateFailure.OtherSigner)
      signed(UpdateSigners(Set.empty)) shouldBe Some(UpdateFailure.OtherSigner)
      signed(UpdateSigners(Set("a", "b"))) shouldBe Some(UpdateFailure.OtherSigner)
      refused(installed.copy(signers = UpdateSigners(Set.empty)), Some(newer), 36) shouldBe Some(UpdateFailure.OtherSigner)
    }
    "be taken with a newer key that proves it took over, and not with an older one" in {
      sameSigner(UpdateSigners(Set("a")), UpdateSigners(Set("b"), Set("a"))) shouldBe true
      sameSigner(UpdateSigners(Set("a")), UpdateSigners(Set("c"), Set("a", "b"))) shouldBe true
      sameSigner(UpdateSigners(Set("b"), Set("a")), UpdateSigners(Set("a"))) shouldBe false
      sameSigner(UpdateSigners(Set("b"), Set("a")), UpdateSigners(Set("c"), Set("a"))) shouldBe false
    }
    "be taken, signed by several, only where all are the same" in {
      sameSigner(UpdateSigners(Set("a", "b")), UpdateSigners(Set("b", "a"))) shouldBe true
      sameSigner(UpdateSigners(Set("a", "b")), UpdateSigners(Set("c"), Set("a", "b"))) shouldBe false
    }
  }

  "An install with no question" should {
    "need an update made for an Android new enough" in {
      List(29, 30).map(maySilently(_, 37)) shouldBe List(false, false)
      List(31 -> 29, 32 -> 29, 33 -> 30, 34 -> 31, 35 -> 33, 36 -> 34, 37 -> 35).foreach { (sdk, target) =>
        maySilently(sdk, target) shouldBe true
        maySilently(sdk, target - 1) shouldBe false
      }
    }
  }

  "A server's answer" should {
    "go on with the file only where its bytes begin where ours end" in {
      answered(206, Some("bytes 100-999/1000"), moved = false, 100L, 1000L) shouldBe UpdateAnswer.Rest
      answered(206, Some("bytes 0-999/1000"), moved = false, 100L, 1000L) shouldBe UpdateAnswer.StartOver
      answered(206, None, moved = false, 100L, 1000L) shouldBe UpdateAnswer.StartOver
      answered(200, None, moved = false, 100L, 1000L) shouldBe UpdateAnswer.Whole
      answered(416, None, moved = false, 1000L, 1000L) shouldBe UpdateAnswer.AllThere
      answered(416, None, moved = false, 100L, 1000L) shouldBe UpdateAnswer.StartOver
    }
    "be asked again later, gone elsewhere with, or taken as a refusal" in {
      List(408, 429, 500, 503).foreach(answered(_, None, moved = false, 0L, 9L) shouldBe UpdateAnswer.Later)
      List(301, 302, 303, 307, 308).foreach(answered(_, None, moved = true, 0L, 9L) shouldBe UpdateAnswer.Elsewhere)
      answered(302, None, moved = false, 0L, 9L) shouldBe UpdateAnswer.Refused(302)
      answered(403, None, moved = false, 0L, 9L) shouldBe UpdateAnswer.Refused(403)
      answered(-1, None, moved = false, 0L, 9L) shouldBe UpdateAnswer.Refused(0)
    }
    "read where a range begins, or that it does not say" in {
      beginsAt(Some("bytes 5-9/10")) shouldBe Some(5L)
      List(None, Some("bytes */10"), Some("items 5-9/10"), Some("bytes x-9/10")).foreach(beginsAt(_) shouldBe None)
    }
  }

  "A redirect" should {
    val token = Map("Authorization" -> "secret")
    "take the headers to the same host alone" in {
      redirected("https://a.example/x/app.apk", "/y.apk", token) shouldBe Some(("https://a.example/y.apk", token))
      redirected("https://a.example/x", "https://a.example:443/y", token).map(_._2) shouldBe Some(token)
      redirected("https://a.example/x", "https://files.example/y", token) shouldBe
        Some(("https://files.example/y", Map.empty))
      redirected("https://a.example/x", "https://a.example:8443/y", token).map(_._2) shouldBe Some(Map.empty)
    }
    "not lead away from https" in {
      redirected("https://a.example/x", "http://a.example/y", token) shouldBe None
      redirected("https://a.example/x", "file:///etc/hosts", token) shouldBe None
      redirected("https://a.example/x", "https://a b/", token) shouldBe None
    }
    "leave the download its own headers" in {
      sent(Map("Range" -> "bytes=1-", "accept-encoding" -> "gzip", "X-Key" -> "1")) shouldBe Map("X-Key" -> "1")
    }
  }

  "Android's answer" should {
    "be a failure of its own kind" in {
      List(2 -> UpdateFailure.InstallBlocked, 3 -> UpdateFailure.InstallAborted, 4 -> UpdateFailure.InstallInvalid,
        5 -> UpdateFailure.InstallConflict, 6 -> UpdateFailure.InstallNoRoom, 7 -> UpdateFailure.InstallIncompatible,
        1 -> UpdateFailure.InstallFailed(1), 8 -> UpdateFailure.InstallFailed(8)).foreach { (status, why) =>
        failure(status, 0, developer = false) shouldBe why
      }
    }
    "tell a verifier's no from the person's, and an older version" in {
      failure(3, -22, developer = false) shouldBe UpdateFailure.InstallBlocked
      failure(3, -21, developer = false) shouldBe UpdateFailure.InstallBlocked
      failure(3, 0, developer = true) shouldBe UpdateFailure.InstallBlocked
      failure(4, -25, developer = false) shouldBe UpdateFailure.NotNewer
    }
    "keep the file only where trying again may do" in {
      List(UpdateFailure.InstallAborted, UpdateFailure.InstallNoRoom, UpdateFailure.InstallNotAllowed)
        .foreach(keeps(_) shouldBe true)
      List(UpdateFailure.WrongHash, UpdateFailure.InstallBlocked, UpdateFailure.InstallConflict,
        UpdateFailure.InstallFailed(1)).foreach(keeps(_) shouldBe false)
    }
  }

  "The bytes" should {
    "be said in lower-case hexadecimal" in {
      hex(Array[Byte](0, 15, -1, -128)) shouldBe "000fff80"
    }
    "need room for what is to come and for Android's copy" in {
      room(100L, 0L) shouldBe 200L
      room(100L, 60L) shouldBe 140L
    }
  }
}
