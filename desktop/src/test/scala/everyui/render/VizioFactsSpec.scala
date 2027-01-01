package everyui.render

import everyui.event.{Key, Keys}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What is known of a Vizio TV, read as the web backend reads it there (VizioFacts): whether the page is on one, what its
  * library says of it, its remote's keys, its caption switch, and how the app starts and leaves. */
class VizioFactsSpec extends AnyWordSpec with Matchers {
  private val desktop = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
  private val windows = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
  private val tv = "Mozilla/5.0 (X11; Linux armv7l) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/72.0.3626.121 Safari/537.36 SmartCast/3.0"

  "detect" should {
    "find one by the address's word, on a page that allows it, now or for the session" in {
      VizioFacts.detect(Some("vizio"), None, "vizio", desktop) shouldBe true
      VizioFacts.detect(Some("Vizio"), None, "tizen, vizio", desktop) shouldBe true
      VizioFacts.detect(None, Some("vizio"), "vizio", desktop) shouldBe true
    }
    "take no word from an address on a page that does not allow it, nor another word" in {
      VizioFacts.detect(Some("vizio"), Some("vizio"), "", desktop) shouldBe false
      VizioFacts.detect(Some("other"), None, "vizio", desktop) shouldBe false
      // the address as it is now, over what the session kept
      VizioFacts.detect(Some(""), Some("vizio"), "vizio", desktop) shouldBe false
      VizioFacts.detect(None, None, "vizio", desktop) shouldBe false
    }
    "find one by its user agent" in {
      VizioFacts.detect(None, None, "", tv) shouldBe true
    }
  }

  "Its library" should {
    "be asked for on a TV, never on a computer or a phone" in {
      VizioFacts.asksLibrary(tv) shouldBe true
      VizioFacts.asksLibrary(windows) shouldBe false
      VizioFacts.asksLibrary("Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15") shouldBe false
    }
    "say the model and the version, or nothing" in {
      val info = """{"MODEL_NAME":"V505-G9","SYSTEM_INFO":{"VERSION":"5.20.2","CHIPSET":2}}"""
      VizioFacts.deviceName(info) shouldBe "Vizio V505-G9"
      VizioFacts.version(info) shouldBe "5.20.2"
      List("", "{}", "no JSON", """{"SYSTEM_INFO":"5"}""").foreach { none =>
        VizioFacts.deviceName(none) shouldBe "Vizio"
        VizioFacts.version(none) shouldBe ""
      }
    }
  }

  "Its remote" should {
    "have its keys by the engine's names, and Back by the codes TVs use" in {
      VizioFacts.keyName(38, "ArrowUp", typing = false) shouldBe None
      List(461 -> "", 10009 -> "Unidentified", 166 -> "BrowserBack", 8 -> "Backspace").foreach { case (code, named) =>
        Keys.of(VizioFacts.keyName(code, named, typing = false).get) shouldBe Key.Back
      }
    }
    "leave a Backspace to a field typed in" in {
      VizioFacts.keyName(8, "Backspace", typing = true) shouldBe None
    }
    "be wondered at only where nothing names a key" in {
      VizioFacts.unknown(9999, "Unidentified") shouldBe true
      VizioFacts.unknown(9999, "") shouldBe true
      VizioFacts.unknown(461, "") shouldBe false
      VizioFacts.unknown(415, "MediaPlay") shouldBe false
    }
  }

  "Its caption switch" should {
    "be read however it is said" in {
      List("true", "1", "\"ON\"", """{"enabled":true}""", """{"state":"on"}""").foreach(VizioFacts.captionsOn(_) shouldBe Some(true))
      List("false", "0", "off", """{"Enabled":false,"language":"en"}""").foreach(VizioFacts.captionsOn(_) shouldBe Some(false))
      List("", "maybe", """{"language":"en"}""", "[1]").foreach(VizioFacts.captionsOn(_) shouldBe None)
      VizioFacts.captions(true).on shouldBe true
      VizioFacts.captions(false).off shouldBe true
    }
  }

  "The app" should {
    "start where its address says, without the word that says it is on a Vizio" in {
      VizioFacts.path("/", "?host=vizio") shouldBe "/"
      VizioFacts.path("/title/12", "?host=vizio&t=5") shouldBe "/title/12?t=5"
      VizioFacts.path("/title/12", "?hostile=1") shouldBe "/title/12?hostile=1"
    }
    "leave by the library, else by closing the page" in {
      var left = List.empty[String]
      VizioFacts.exit(Some(() => left :+= "library"), () => left :+= "close") shouldBe "exitApplication"
      VizioFacts.exit(None, () => left :+= "close") shouldBe "close"
      left shouldBe List("library", "close")
    }
  }
}
