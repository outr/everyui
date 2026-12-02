package everyui.qt

import everyui.Window
import everyui.passkey.{BrowserPasskeys, PasskeyResult, Passkeys, StubBrowser}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Passkeys on the Qt backend, handed to the person's browser on the app's origin and answered on the loopback
  * (`everyui.passkey.BrowserPasskeys`), with a stub in the browser's place (`StubBrowser`, through
  * `BrowserPasskeys.opener`: no browser is opened, nothing is asked of the session): none until the app names its
  * passkey page; the page opened with the request in its fragment (the mode, the options, a state, the loopback to
  * answer, the app's words); a credential answered (and the window that asked brought to the front), a cancel, the
  * browser's errors; an answer with a wrong state refused while the request goes on; the answer again (a replay)
  * finding no one, and an old state refused by the next request; the time running out; another request ending the one
  * waiting; a browser that would not open. On both editions. */
class QtPasskeySpec extends AnyWordSpec with Matchers with OnQtThread with BeforeAndAfterAll {
  QtLayerSpec.started

  private val browser = new StubBrowser
  private val page = "https://app.example/everyui-passkey"
  private var raised = 0
  private var raiser: () => Unit = () => ()

  override def beforeAll(): Unit = OnQtThread.run {
    BrowserPasskeys.opener = browser.open
    raiser = Window.current.raiser
    Window.current.raiser = () => raised += 1
  }

  override def afterAll(): Unit = OnQtThread.run {
    BrowserPasskeys.cancelWaiting()
    BrowserPasskeys.opener = url => everyui.render.Platform.openUrl(url)
    BrowserPasskeys.waitFor = None
    Passkeys.browserPage @= ""
    Window.current.raiser = raiser
    pump(100.0)
  }

  private def pump(ms: Double = 40.0): Unit = Abi.eui_test_pump(ms)

  private def until(seconds: Double)(f: => Boolean): Boolean = {
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (!f && System.nanoTime() < end) pump(20.0)
    f
  }

  private val options = """{"publicKey":{"challenge":"Y2hhbGxlbmdl","rpId":"app.example","timeout":60000,"userVerification":"preferred"}}"""
  private val credential = """{"id":"AQID","rawId":"AQID","type":"public-key","response":{"clientDataJSON":"e30","authenticatorData":"AA","signature":"AA","userHandle":null},"clientExtensionResults":{}}"""

  // a request started as the app starts one, its answer kept as it comes
  private class Asked(mode: String) {
    @volatile var result: Option[PasskeyResult] = None
    private val before = browser.opened.size
    (if (mode == "create") Passkeys.create(options) else Passkeys.get(options)).map(r => result = Some(r)).start()
    pump()
    val opened: Boolean = browser.opened.size == before + 1
    private val url = if (opened) browser.opened.last else ""
    lazy val request: Map[String, Any] = StubBrowser.request(url)
    def state: String = request("state").toString
    def returnTo: String = request("return").toString
    def answered: Boolean = until(10.0)(result.nonEmpty)
  }

  "Passkeys with no passkey page named" should {
    "be unsupported, every request answered at once as such" in OnQtThread.run {
      Passkeys.browserPage @= ""
      Passkeys.supported shouldBe false
      val asked = new Asked("get")
      asked.result shouldBe Some(PasskeyResult.PasskeyUnsupported)
      asked.opened shouldBe false
      var autofill: Option[PasskeyResult] = None
      Passkeys.autofill(options).map(r => autofill = Some(r)).start()
      pump()
      autofill shouldBe Some(PasskeyResult.PasskeyUnsupported)
    }
  }

  "Passkeys handed to the browser" should {
    "open the app's passkey page with the request in its fragment, and hear the credential" in OnQtThread.run {
      Passkeys.browserPage @= page
      Passkeys.supported shouldBe true
      raised = 0
      val asked = new Asked("get")
      asked.opened shouldBe true
      browser.opened.last should startWith(page + "#everyui=")
      asked.request("mode") shouldBe "get"
      asked.request("options") shouldBe options
      asked.state.length shouldBe 22
      asked.returnTo should fullyMatch regex """http://127\.0\.0\.1:[0-9]+/everyui-passkey"""
      val words = asked.request("words").asInstanceOf[Map[String, Any]]
      words("signIn").toString should include(Host.app)
      words.keySet shouldBe Set("signIn", "create", "body", "continue", "retry", "failed", "cancel")
      asked.result shouldBe None
      val (status, body) = StubBrowser.answer(asked.returnTo, asked.state, StubBrowser.credential(credential))
      status shouldBe 200
      body should include(Host.app)
      asked.answered shouldBe true
      asked.result shouldBe Some(PasskeyResult.Credential(credential))
      raised shouldBe 1
    }

    "make a passkey, and hear the person cancel it" in OnQtThread.run {
      val asked = new Asked("create")
      asked.request("mode") shouldBe "create"
      StubBrowser.answer(asked.returnTo, asked.state, "cancelled=1")._1 shouldBe 200
      asked.answered shouldBe true
      asked.result shouldBe Some(PasskeyResult.PasskeyCancelled)
    }

    "hear the browser's errors: one it failed with, and NotAllowedError as cancelled" in OnQtThread.run {
      val failed = new Asked("create")
      StubBrowser.answer(failed.returnTo, failed.state,
        "error=" + java.net.URLEncoder.encode("InvalidStateError: already registered", "UTF-8"))._1 shouldBe 200
      failed.answered shouldBe true
      failed.result shouldBe Some(PasskeyResult.PasskeyFailed("InvalidStateError: already registered"))
      val closed = new Asked("get")
      StubBrowser.answer(closed.returnTo, closed.state, "error=NotAllowedError%3A%20timed%20out")._1 shouldBe 200
      closed.answered shouldBe true
      closed.result shouldBe Some(PasskeyResult.PasskeyCancelled)
    }

    "refuse an answer with a wrong state, or to another path, and go on waiting for its own" in OnQtThread.run {
      val asked = new Asked("get")
      val (status, body) = StubBrowser.answer(asked.returnTo, "not-the-state", StubBrowser.credential(credential))
      status shouldBe 400
      body should include(Host.app)
      StubBrowser.answer(asked.returnTo, "", StubBrowser.credential(credential))._1 shouldBe 400
      StubBrowser.get(asked.returnTo, "/favicon.ico")._1 shouldBe 404
      StubBrowser.get(asked.returnTo, "/everyui-passkey?state=" + asked.state)._1 shouldBe 400
      pump(200.0)
      asked.result shouldBe None
      StubBrowser.answer(asked.returnTo, asked.state, StubBrowser.credential(credential))._1 shouldBe 200
      asked.answered shouldBe true
      asked.result shouldBe Some(PasskeyResult.Credential(credential))
    }

    "refuse the answer given again (a replay), and an old state at the next request" in OnQtThread.run {
      val first = new Asked("get")
      StubBrowser.answer(first.returnTo, first.state, StubBrowser.credential(credential))._1 shouldBe 200
      first.answered shouldBe true
      // the port let go: the same answer again finds no one, and changes nothing
      StubBrowser.answer(first.returnTo, first.state, StubBrowser.credential(credential))._1 shouldBe 0
      pump(200.0)
      first.result shouldBe Some(PasskeyResult.Credential(credential))
      val second = new Asked("get")
      second.state should not be first.state
      StubBrowser.answer(second.returnTo, first.state, StubBrowser.credential(credential))._1 shouldBe 400
      pump(200.0)
      second.result shouldBe None
      StubBrowser.answer(second.returnTo, second.state, "cancelled=1")._1 shouldBe 200
      second.answered shouldBe true
      second.result shouldBe Some(PasskeyResult.PasskeyCancelled)
    }

    "answer cancelled once its time runs out, its port let go" in OnQtThread.run {
      BrowserPasskeys.waitFor = Some(1.0)
      try {
        raised = 0
        val asked = new Asked("get")
        asked.answered shouldBe true
        asked.result shouldBe Some(PasskeyResult.PasskeyCancelled)
        StubBrowser.answer(asked.returnTo, asked.state, StubBrowser.credential(credential))._1 shouldBe 0
        raised shouldBe 0
      } finally BrowserPasskeys.waitFor = None
    }

    "end the request waiting as another starts, one at a time" in OnQtThread.run {
      val first = new Asked("get")
      val second = new Asked("create")
      first.answered shouldBe true
      first.result shouldBe Some(PasskeyResult.PasskeyCancelled)
      StubBrowser.answer(first.returnTo, first.state, StubBrowser.credential(credential))._1 shouldBe 0
      second.result shouldBe None
      StubBrowser.answer(second.returnTo, second.state, StubBrowser.credential(credential))._1 shouldBe 200
      second.answered shouldBe true
      second.result shouldBe Some(PasskeyResult.Credential(credential))
    }

    "fail where the browser would not open" in OnQtThread.run {
      BrowserPasskeys.opener = _ => throw new IllegalStateException("no browser")
      try {
        val asked = new Asked("get")
        asked.answered shouldBe true
        asked.result shouldBe Some(PasskeyResult.PasskeyFailed("the browser would not open"))
      } finally BrowserPasskeys.opener = browser.open
    }
  }
}
