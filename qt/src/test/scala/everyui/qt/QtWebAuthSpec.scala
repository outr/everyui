package everyui.qt

import everyui.Window
import everyui.component.Modal
import everyui.render.QtWebAuth
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** A security key's request on a WebView's page (Qt WebEngine's QWebEngineWebAuthUxRequest, Qt 6.7 and later), put to
  * the person in EveryUI's dialog (`QtWebAuth`). The dialog, driven as the layer tells each state (`EUI_WEB_AUTH`) and
  * its answers kept as `eui_web_auth` would get them: an account chosen among the key's; a PIN asked for, refused
  * while too short, said wrong with the attempts left; a PIN chosen, refused until its confirmation matches; the key to
  * touch; a failure with Try again where it can help and without where it cannot; the request ended, the dialog gone;
  * and put down by the person, the request cancelled. Qt WebEngine makes no request without a security key there:
  * the example's `--demo=webauth` page (a key asked for on http://localhost) heard its page's signal, and its
  * `navigator.credentials.get` waited with no request made (60 s, its own timeout 8 s, under bwrap with no /dev of the
  * keys and without), so the layer's half (EUI_WEB_AUTH told, eui_web_auth answered) is tried with a key alone. */
class QtWebAuthSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private var answers = Vector.empty[(Int, String)]
  private lazy val auth = OnQtThread.run(new QtWebAuth(Window.current, (a, v) => answers = answers :+ (a -> v)))

  private def pump(ms: Double = 60.0): Unit = Abi.eui_test_pump(ms)

  "The security key dialog" should {
    "offer the key's accounts for the site, and answer the one chosen" in OnQtThread.run {
      auth.heard(1, "example.com\nada@example.com\nbo@example.com")
      pump()
      auth.showing shouldBe "account"
      auth.accounts shouldBe List("ada@example.com", "bo@example.com")
      auth.said.head shouldBe "Choose an account"
      auth.said(1) should include("example.com")
      Modal.showing shouldBe true
      auth.choose("bo@example.com")
      answers.last shouldBe (2 -> "bo@example.com")
    }

    "ask for its PIN, refuse one too short, and say a wrong one with the attempts left" in OnQtThread.run {
      // asked (2), no error, at least 4, 8 attempts
      auth.heard(2, "example.com\n2\n0\n4\n8")
      pump()
      auth.showing shouldBe "pin"
      auth.said.head shouldBe "Enter your security key's PIN"
      val before = answers.size
      auth.givePin("12", "") shouldBe false
      answers.size shouldBe before
      auth.said.last shouldBe "The PIN must have at least 4 characters."
      auth.givePin("1234", "") shouldBe true
      answers.last shouldBe (3 -> "1234")
      // wrong (2), 7 left
      auth.heard(2, "example.com\n2\n2\n4\n7")
      pump()
      auth.said should contain("Wrong PIN. Attempts left: 7")
    }

    "have a PIN chosen and confirmed before it is sent" in OnQtThread.run {
      // set (0), at least 6
      auth.heard(2, "example.com\n0\n0\n6\n8")
      pump()
      auth.said.head shouldBe "Choose a PIN for your security key"
      val before = answers.size
      auth.givePin("123456", "654321") shouldBe false
      auth.said.last shouldBe "The PINs don't match."
      answers.size shouldBe before
      auth.givePin("123456", "123456") shouldBe true
      answers.last shouldBe (3 -> "123456")
    }

    "ask for the key to be touched, and cancel it" in OnQtThread.run {
      auth.heard(3, "example.com")
      pump()
      auth.showing shouldBe "touch"
      auth.said shouldBe List("Touch your security key", "Insert your security key and touch it to continue with example.com.")
      auth.cancel()
      answers.last shouldBe (0 -> "")
    }

    "say why it failed, with Try again where trying again can help" in OnQtThread.run {
      auth.heard(4, "example.com\n0")
      pump()
      auth.showing shouldBe "failed"
      auth.said shouldBe List("The security key couldn't be used.", "The time to use your security key ran out.")
      auth.retries shouldBe true
      auth.retry()
      answers.last shouldBe (1 -> "")
      auth.heard(4, "example.com\n4")
      pump()
      auth.said.last shouldBe "This security key is locked. Reset it to use it again."
      auth.retries shouldBe false
      auth.heard(4, "example.com\n2")
      pump()
      auth.said.last shouldBe "This security key is already registered with example.com."
    }

    "go once the request is over" in OnQtThread.run {
      auth.heard(6, "example.com")
      pump()
      auth.showing shouldBe ""
      Modal.showing shouldBe false
    }

    "cancel the request when the person puts it down" in OnQtThread.run {
      auth.heard(3, "example.com")
      pump()
      Modal.showing shouldBe true
      val before = answers.size
      Modal.close()
      pump()
      answers.size shouldBe before + 1
      answers.last shouldBe (0 -> "")
      auth.heard(5, "example.com")
      pump()
      auth.showing shouldBe ""
      Modal.showing shouldBe false
    }
  }

}
