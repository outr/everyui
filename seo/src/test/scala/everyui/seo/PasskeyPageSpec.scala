package everyui.seo

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets.UTF_8

/** The passkey page a desktop app hands its passkeys to (`PasskeyPage`), as a server serves it: at its path (with a
  * query, as the browser asks for it) and no other; its script in the page, run by its hash alone under the headers'
  * Content-Security-Policy, which also keeps it out of frames and its address out of the referrer; and answering only
  * a loopback. webcheck's PasskeyPageCheck runs it in Chrome. */
class PasskeyPageSpec extends AnyWordSpec with Matchers {
  "The passkey page" should {
    "be answered at its path, and nowhere else" in {
      PasskeyPage.answer("/everyui-passkey").map(a => (a.status, a.contentType)) shouldBe Some((200, "text/html; charset=utf-8"))
      PasskeyPage.answer("/everyui-passkey?x=1").nonEmpty shouldBe true
      PasskeyPage.answer("/passkey", at = "/passkey").nonEmpty shouldBe true
      PasskeyPage.answer("/").isEmpty shouldBe true
      PasskeyPage.answer("/everyui-passkey/other").isEmpty shouldBe true
    }

    "carry its script, run by its hash under its Content-Security-Policy" in {
      PasskeyPage.html should include("<script>" + PasskeyPage.script + "</script>")
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(PasskeyPage.script.getBytes(UTF_8))
      val csp = PasskeyPage.headers.toMap.apply("Content-Security-Policy")
      csp should include("script-src 'sha256-" + java.util.Base64.getEncoder.encodeToString(digest) + "'")
      csp should include("frame-ancestors 'none'")
      csp should include("connect-src 'none'")
      // a form only to the loopback, for a credential with its PRF's results
      csp should include("form-action http://127.0.0.1:*;")
      PasskeyPage.headers.toMap.apply("Referrer-Policy") shouldBe "no-referrer"
      PasskeyPage.headers.toMap.apply("Cache-Control") shouldBe "no-store"
    }

    "answer only a loopback" in {
      PasskeyPage.script should include("""/^http:\/\/(127\.0\.0\.1|\[::1\]):[0-9]{1,5}\/everyui-passkey$/""")
    }

    "post a credential with its PRF's results in a form's body, never in an address" in {
      PasskeyPage.script should include("if (prf && prf.results) post(credential); else answer(\"credential=\" + credential);")
      PasskeyPage.script should include("f.method = \"post\";")
    }
  }
}
