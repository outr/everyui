package everyui.passkey

import everyui.FxSpec
import everyui.push.PushJson

import java.nio.charset.StandardCharsets.UTF_8

/** Passkeys on the JavaFX desktop, handed to the person's browser on the app's origin (`BrowserPasskeys`, the Qt
  * backend's too: QtPasskeySpec has the rest), with a stub in the browser's place (`StubBrowser`: no browser opened):
  * none until the app names its passkey page, every request then answered at once as unsupported; with it, the page
  * opened with the request, and the credential heard back on the loopback. No autofill. */
class PasskeySpec extends FxSpec {
  private val browser = new StubBrowser

  override def afterAll(): Unit = {
    fx {
      BrowserPasskeys.cancelWaiting()
      BrowserPasskeys.opener = url => everyui.render.Platform.openUrl(url)
      Passkeys.browserPage @= ""
    }
    super.afterAll()
  }

  private def answer(start: (PasskeyResult => Unit) => Unit): PasskeyResult = {
    var result: Option[PasskeyResult] = None
    fx(start(r => result = Some(r)))
    result.get
  }

  "Passkeys on the desktop with no passkey page" should {
    "say there are none" in {
      Passkeys.supported shouldBe false
      var autofill: Option[Boolean] = None
      fx(Passkeys.autofillable.map(a => autofill = Some(a)).start())
      autofill shouldBe Some(false)
    }

    "answer every request at once as unsupported" in {
      answer(done => Passkeys.create("{}").map(done).start()) shouldBe PasskeyResult.PasskeyUnsupported
      answer(done => Passkeys.get("{}").map(done).start()) shouldBe PasskeyResult.PasskeyUnsupported
      answer(done => Passkeys.autofill("{}").map(done).start()) shouldBe PasskeyResult.PasskeyUnsupported
    }
  }

  "Passkeys on the desktop with a passkey page" should {
    "open it in the browser with the request, and hear the credential back on the loopback" in {
      val credential = """{"id":"AQID","type":"public-key","response":{"clientDataJSON":"e30"}}"""
      var result: Option[PasskeyResult] = None
      fx {
        BrowserPasskeys.opener = browser.open
        Passkeys.browserPage @= "https://app.example/everyui-passkey"
        Passkeys.supported shouldBe true
        Passkeys.get("""{"challenge":"AA","rpId":"app.example"}""").map(r => result = Some(r)).start()
      }
      browser.opened.size shouldBe 1
      val request = browser.request
      request("mode") shouldBe "get"
      StubBrowser.answer(request("return").toString, "wrong", StubBrowser.credential(credential))._1 shouldBe 400
      StubBrowser.answer(request("return").toString, request("state").toString, StubBrowser.credential(credential))._1 shouldBe 200
      val end = System.nanoTime() + 10000000000L
      while (fx(result).isEmpty && System.nanoTime() < end) Thread.sleep(20L)
      result shouldBe Some(PasskeyResult.Credential(credential))
    }

    "hand the page a PRF's salts in the options, and hear its results posted in a form's body, kept from the server" in {
      val salt = "backup".getBytes(UTF_8)
      val output = Array.tabulate[Byte](32)(i => (i * 9 + 1).toByte)
      val credential = "{\"id\":\"AQID\",\"type\":\"public-key\",\"response\":{\"clientDataJSON\":\"e30\"}," +
        "\"clientExtensionResults\":{\"prf\":{\"results\":{\"first\":\"" + PasskeyBase64Url.encode(output) + "\"}}}}"
      var result: Option[PasskeyResult] = None
      fx {
        BrowserPasskeys.opener = browser.open
        Passkeys.browserPage @= "https://app.example/everyui-passkey"
        Passkeys.get("""{"challenge":"AA","rpId":"app.example"}""", Some(PrfRequest.salts(salt)))
          .map(r => result = Some(r)).start()
      }
      val request = browser.request
      val options = PushJson.parse(request("options").toString).get.asInstanceOf[Map[String, Any]]
      val prf = options("extensions").asInstanceOf[Map[String, Any]]("prf").asInstanceOf[Map[String, Any]]
      prf("eval").asInstanceOf[Map[String, Any]]("first") shouldBe PasskeyBase64Url.encode(salt)
      StubBrowser.post(request("return").toString, StubBrowser.form("wrong", credential))._1 shouldBe 400
      StubBrowser.post(request("return").toString, StubBrowser.form(request("state").toString, credential))._1 shouldBe 200
      val end = System.nanoTime() + 10000000000L
      while (fx(result).isEmpty && System.nanoTime() < end) Thread.sleep(20L)
      result.flatMap(_.prf).map(_.first.toVector) shouldBe Some(output.toVector)
      result match {
        case Some(PasskeyResult.Credential(sent)) =>
          sent should not include PasskeyBase64Url.encode(output)
          sent should include("\"id\":\"AQID\"")
        case other => fail(other.toString)
      }
    }
  }
}
