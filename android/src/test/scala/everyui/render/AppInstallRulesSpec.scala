package everyui.render

import everyui.update.UpdateFailure
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What `Platform.installApp` decides (`AppInstallRules`): which file it hands to the system, what it says where it does
  * not, and which screen it starts at the system's word. */
class AppInstallRulesSpec extends AnyWordSpec with Matchers {
  import AppInstallRules.*

  private val self = "com.example.app"
  private val installed = UpdateFacts(self, 7L, "1.7", 24, 36, UpdateSigners(Set("a")))
  private val confirm = "android.content.pm.action.CONFIRM_INSTALL"

  "A file" should {
    "go in where it is this app, signed the same, newer or the same version again" in {
      refused(installed, Some(installed.copy(code = 8L)), 30) shouldBe None
      refused(installed, Some(installed), 30) shouldBe None
    }
    "be refused where it is older, another app, signed by someone else, or none" in {
      refused(installed, Some(installed.copy(code = 6L)), 30) shouldBe Some(UpdateFailure.NotNewer)
      refused(installed, Some(installed.copy(pkg = "com.example.other")), 30) shouldBe Some(UpdateFailure.OtherApp)
      refused(installed, Some(installed.copy(signers = UpdateSigners(Set("b")))), 30) shouldBe
        Some(UpdateFailure.OtherSigner)
      refused(installed, None, 30) shouldBe Some(UpdateFailure.NotAnApp)
    }
    "have words of its own for each refusal" in {
      val all = List(UpdateFailure.NotAnApp, UpdateFailure.OtherApp, UpdateFailure.OtherSigner, UpdateFailure.NotNewer,
        UpdateFailure.InstallIncompatible, UpdateFailure.InstallFailed(1)).map(words)
      all.distinct.size shouldBe all.size
    }
  }

  "What went wrong" should {
    "be said with no address in it" in {
      val secret = "https://example.com/app.apk?token=secret"
      List(new java.net.UnknownHostException(secret), new java.net.ConnectException(secret),
        new java.net.SocketTimeoutException(secret), new javax.net.ssl.SSLHandshakeException(secret),
        new java.io.FileNotFoundException(secret), new java.net.MalformedURLException(secret)).foreach { t =>
        trouble(t) should startWith("The update failed: ")
        trouble(t) should not include "example.com"
        trouble(t) should not include "secret"
      }
    }
  }

  "An address" should {
    "be open where it is plain http" in {
      List("http://example.com/a", " HTTP://example.com/a").foreach(open(_) shouldBe true)
      open("https://example.com/a") shouldBe false
    }
  }

  "A screen" should {
    "be started where it is an app's that came with the device" in {
      asks(self, Some("com.android.packageinstaller"), Some(true), confirm) shouldBe true
    }
    "not be started where it is this app's own, another app's, or nobody's in particular" in {
      asks(self, Some(self), Some(false), confirm) shouldBe false
      asks(self, Some(self), Some(true), confirm) shouldBe false
      asks(self, Some("com.example.other"), Some(false), confirm) shouldBe false
      asks(self, None, None, confirm) shouldBe false
      asks(self, Some(""), None, confirm) shouldBe false
    }
    "be started from a package Android hides only where it is the question" in {
      questions.foreach(asks(self, Some("com.google.android.packageinstaller"), None, _) shouldBe true)
      asks(self, Some("com.example.hidden"), None, "android.intent.action.VIEW") shouldBe false
    }
  }
}
