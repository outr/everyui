package everyui.passkey

import everyui.push.PushJson
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets.UTF_8

/** WebAuthn's PRF extension in its JSON form (`PasskeyPrf`), as every platform with passkeys asks for it and reads
  * it: base64url both ways at every length (none, one or two bytes left over) and with the URL alphabet's `-` and `_`;
  * the salts put into the server's options, bare or under "publicKey", beside the extensions already there; the
  * results read from a credential and taken out of the JSON the server is sent; `enabled` on a registration; and a
  * credential without them as it was, with no PRF and no failure. */
class PasskeyPrfSpec extends AnyWordSpec with Matchers {
  private def bytes(values: Int*): Array[Byte] = values.map(_.toByte).toArray

  private def parsed(json: String): Map[String, Any] = PushJson.parse(json) match {
    case Some(m: Map[?, ?]) => m.asInstanceOf[Map[String, Any]]
    case other => fail("not a JSON object: " + json + " (" + other.toString + ")")
  }

  private def at(json: Map[String, Any], path: String*): Any =
    path.foldLeft(json: Any)((value, key) => value match {
      case m: Map[?, ?] => m.asInstanceOf[Map[String, Any]].getOrElse(key, fail("no " + key + " in " + value.toString))
      case _ => fail("not an object at " + key)
    })

  "PasskeyBase64Url" should {
    "write bytes unpadded, at every length" in {
      PasskeyBase64Url.encode(Array.emptyByteArray) shouldBe ""
      PasskeyBase64Url.encode("f".getBytes(UTF_8)) shouldBe "Zg"
      PasskeyBase64Url.encode("fo".getBytes(UTF_8)) shouldBe "Zm8"
      PasskeyBase64Url.encode("foo".getBytes(UTF_8)) shouldBe "Zm9v"
      PasskeyBase64Url.encode("foob".getBytes(UTF_8)) shouldBe "Zm9vYg"
      PasskeyBase64Url.encode("fooba".getBytes(UTF_8)) shouldBe "Zm9vYmE"
      PasskeyBase64Url.encode("foobar".getBytes(UTF_8)) shouldBe "Zm9vYmFy"
    }

    "write the URL alphabet's - and _, never + and /" in {
      PasskeyBase64Url.encode(bytes(0xfb, 0xff)) shouldBe "-_8"
      PasskeyBase64Url.encode(bytes(0xff, 0xff, 0xff)) shouldBe "____"
      PasskeyBase64Url.encode(bytes(0xfb, 0xef, 0xbe)) shouldBe "----"
      PasskeyBase64Url.encode(bytes(0x00, 0x00, 0x00)) shouldBe "AAAA"
    }

    "read back what it writes, at lengths 0 to 3 mod 3 and every byte" in {
      (0 to 40).foreach { n =>
        val in = Array.tabulate[Byte](n)(i => ((i * 37 + n * 11) & 0xff).toByte)
        val text = PasskeyBase64Url.encode(in)
        text.contains('=') shouldBe false
        text.contains('+') shouldBe false
        text.contains('/') shouldBe false
        PasskeyBase64Url.decode(text).map(_.toVector) shouldBe Some(in.toVector)
      }
      val all = Array.tabulate[Byte](256)(_.toByte)
      PasskeyBase64Url.decode(PasskeyBase64Url.encode(all)).map(_.toVector) shouldBe Some(all.toVector)
    }

    "agree with the JDK's URL encoder" in {
      (0 to 9).foreach { n =>
        val in = Array.tabulate[Byte](n * 7)(i => (i * 151 + 3).toByte)
        PasskeyBase64Url.encode(in) shouldBe java.util.Base64.getUrlEncoder.withoutPadding.encodeToString(in)
      }
    }

    "read padding and the standard alphabet too" in {
      PasskeyBase64Url.decode("Zg==").map(_.toVector) shouldBe Some("f".getBytes(UTF_8).toVector)
      PasskeyBase64Url.decode("Zm8=").map(_.toVector) shouldBe Some("fo".getBytes(UTF_8).toVector)
      PasskeyBase64Url.decode("+/8").map(_.toVector) shouldBe Some(bytes(0xfb, 0xff).toVector)
      PasskeyBase64Url.decode("-_8").map(_.toVector) shouldBe Some(bytes(0xfb, 0xff).toVector)
      PasskeyBase64Url.decode("").map(_.toVector) shouldBe Some(Vector.empty)
    }

    "refuse what is not base64" in {
      PasskeyBase64Url.decode("Z") shouldBe None
      PasskeyBase64Url.decode("Zm9vY") shouldBe None
      PasskeyBase64Url.decode("Zm 9v") shouldBe None
      PasskeyBase64Url.decode("Zm=9v") shouldBe None
      PasskeyBase64Url.decode("Zm9v!") shouldBe None
    }
  }

  "PasskeyPrf.request" should {
    val salt = "first salt".getBytes(UTF_8)
    val next = bytes(0xfb, 0xff, 0xfe)

    "leave the options as they are where no PRF is asked" in {
      val options = """{"challenge":"AA","rpId":"app.example"}"""
      PasskeyPrf.request(options, None, creating = false) shouldBe options
    }

    "put the salts in extensions.prf.eval as base64url, the rest kept" in {
      val options = """{"challenge":"AAEC","rpId":"app.example","timeout":60000,"userVerification":"required"}"""
      val asked = parsed(PasskeyPrf.request(options, Some(PrfRequest.salts(salt, Some(next))), creating = false))
      at(asked, "extensions", "prf", "eval", "first") shouldBe PasskeyBase64Url.encode(salt)
      at(asked, "extensions", "prf", "eval", "second") shouldBe "-__-"
      asked("challenge") shouldBe "AAEC"
      asked("rpId") shouldBe "app.example"
      asked("timeout") shouldBe 60000.0
      asked("userVerification") shouldBe "required"
    }

    "write whole numbers as whole, as a server's library reads them" in {
      val options = """{"challenge":"AA","pubKeyCredParams":[{"type":"public-key","alg":-7}],"timeout":60000}"""
      val asked = PasskeyPrf.request(options, Some(PrfRequest.salts(salt)), creating = true)
      asked should include("\"alg\":-7")
      asked should include("\"timeout\":60000")
      asked should not include "60000.0"
    }

    "leave out a second salt where none is asked" in {
      val asked = parsed(PasskeyPrf.request("{\"challenge\":\"AA\"}", Some(PrfRequest.salts(salt)), creating = false))
      at(asked, "extensions", "prf", "eval").asInstanceOf[Map[String, Any]].keySet shouldBe Set("first")
    }

    "keep the options under publicKey, and the extensions already there" in {
      val options = """{"publicKey":{"challenge":"AA","extensions":{"credProps":true,"prf":{"eval":{"first":"AA"}}}}}"""
      val asked = parsed(PasskeyPrf.request(options, Some(PrfRequest.salts(salt)), creating = true))
      asked.keySet shouldBe Set("publicKey")
      at(asked, "publicKey", "challenge") shouldBe "AA"
      at(asked, "publicKey", "extensions", "credProps") shouldBe true
      // the app's salts in place of the server's
      at(asked, "publicKey", "extensions", "prf", "eval", "first") shouldBe PasskeyBase64Url.encode(salt)
    }

    "ask a registration only whether it has a PRF, with nothing evaluated" in {
      val asked = parsed(PasskeyPrf.request("{\"challenge\":\"AA\"}", Some(PrfRequest.enabledOnly), creating = true))
      at(asked, "extensions", "prf") shouldBe Map.empty
    }

    "name each passkey's salts in evalByCredential on a sign-in, and never on a registration" in {
      val request = PrfRequest(eval = Some(PrfSalts(salt)), byCredential = Map("AQID" -> PrfSalts(next)))
      val signIn = parsed(PasskeyPrf.request("{\"challenge\":\"AA\"}", Some(request), creating = false))
      at(signIn, "extensions", "prf", "evalByCredential", "AQID", "first") shouldBe "-__-"
      at(signIn, "extensions", "prf", "eval", "first") shouldBe PasskeyBase64Url.encode(salt)
      val made = parsed(PasskeyPrf.request("{\"challenge\":\"AA\"}", Some(request), creating = true))
      at(made, "extensions", "prf").asInstanceOf[Map[String, Any]].keySet shouldBe Set("eval")
    }

    "keep strings exactly, escapes and all" in {
      val options = "{\"challenge\":\"AA\",\"rp\":{\"name\":\"Ada \\\"the\\\" app \\u00e9\\n\"}}"
      val asked = parsed(PasskeyPrf.request(options, Some(PrfRequest.salts(salt)), creating = true))
      at(asked, "rp", "name") shouldBe "Ada \"the\" app é\n"
    }

    "leave what is not a JSON object for the platform to refuse" in {
      PasskeyPrf.request("not json", Some(PrfRequest.salts(salt)), creating = false) shouldBe "not json"
    }
  }

  "PasskeyPrf.answer" should {
    val first = Array.tabulate[Byte](32)(i => (i * 7 + 250).toByte)
    val second = Array.tabulate[Byte](32)(i => (255 - i).toByte)

    def credential(extensions: String): String =
      "{\"id\":\"AQID\",\"rawId\":\"AQID\",\"type\":\"public-key\",\"response\":{\"clientDataJSON\":\"e30\"," +
        "\"authenticatorData\":\"AA\",\"signature\":\"AA\",\"userHandle\":null},\"clientExtensionResults\":" +
        extensions + "}"

    "read the results, and take them out of the JSON the server is sent" in {
      val json = credential("{\"prf\":{\"results\":{\"first\":\"" + PasskeyBase64Url.encode(first) + "\",\"second\":\"" +
        PasskeyBase64Url.encode(second) + "\"}},\"credProps\":{\"rk\":true}}")
      val result = PasskeyPrf.answer(PasskeyResult.Credential(json))
      result.prf.map(_.first.toVector) shouldBe Some(first.toVector)
      result.prf.flatMap(_.second).map(_.toVector) shouldBe Some(second.toVector)
      result.prfEnabled shouldBe None
      result match {
        case PasskeyResult.Credential(sent) =>
          sent should not include PasskeyBase64Url.encode(first)
          sent should not include PasskeyBase64Url.encode(second)
          sent should not include "results"
          val back = parsed(sent)
          at(back, "clientExtensionResults").asInstanceOf[Map[String, Any]].keySet shouldBe Set("credProps")
          at(back, "clientExtensionResults", "credProps", "rk") shouldBe true
          at(back, "response", "signature") shouldBe "AA"
          at(back, "response", "userHandle") shouldBe (null: Any)
          back("id") shouldBe "AQID"
        case other => fail(other.toString)
      }
    }

    "read one result where one salt was asked" in {
      val json = credential("{\"prf\":{\"results\":{\"first\":\"" + PasskeyBase64Url.encode(first) + "\"}}}")
      val result = PasskeyPrf.answer(PasskeyResult.Credential(json))
      result.prf.map(_.first.toVector) shouldBe Some(first.toVector)
      result.prf.flatMap(_.second) shouldBe None
    }

    "say whether a registration's passkey has a PRF, keeping that for the server" in {
      val json = credential("{\"prf\":{\"enabled\":true}}")
      val result = PasskeyPrf.answer(PasskeyResult.Credential(json))
      result.prfEnabled shouldBe Some(true)
      result.prf shouldBe None
      result shouldBe PasskeyResult.Credential(json)
      PasskeyPrf.answer(PasskeyResult.Credential(credential("{\"prf\":{\"enabled\":false}}"))).prfEnabled shouldBe Some(false)
    }

    "keep enabled beside the results a registration evaluated" in {
      val json = credential("{\"prf\":{\"enabled\":true,\"results\":{\"first\":\"" + PasskeyBase64Url.encode(first) + "\"}}}")
      val result = PasskeyPrf.answer(PasskeyResult.Credential(json))
      result.prfEnabled shouldBe Some(true)
      result.prf.map(_.first.toVector) shouldBe Some(first.toVector)
      result match {
        case PasskeyResult.Credential(sent) =>
          at(parsed(sent), "clientExtensionResults", "prf") shouldBe Map("enabled" -> true)
        case other => fail(other.toString)
      }
    }

    "leave a credential without the extension as it was: no PRF, and no failure" in {
      val none = credential("{}")
      PasskeyPrf.answer(PasskeyResult.Credential(none)) shouldBe PasskeyResult.Credential(none)
      PasskeyPrf.answer(PasskeyResult.Credential(none)).prf shouldBe None
      PasskeyPrf.answer(PasskeyResult.Credential(none)).prfEnabled shouldBe None
      val empty = credential("{\"prf\":{}}")
      PasskeyPrf.answer(PasskeyResult.Credential(empty)).prf shouldBe None
      val bare = "{\"id\":\"AQID\",\"type\":\"public-key\",\"response\":{\"clientDataJSON\":\"e30\"}}"
      PasskeyPrf.answer(PasskeyResult.Credential(bare)) shouldBe PasskeyResult.Credential(bare)
    }

    "give no PRF for results that are not base64url" in {
      val json = credential("{\"prf\":{\"results\":{\"first\":\"not base64!\"}}}")
      val result = PasskeyPrf.answer(PasskeyResult.Credential(json))
      result.prf shouldBe None
      result match {
        case PasskeyResult.Credential(sent) => sent should not include "not base64!"
        case other => fail(other.toString)
      }
    }

    "pass every other answer through" in {
      PasskeyPrf.answer(PasskeyResult.PasskeyCancelled) shouldBe PasskeyResult.PasskeyCancelled
      PasskeyPrf.answer(PasskeyResult.PasskeyUnsupported) shouldBe PasskeyResult.PasskeyUnsupported
      PasskeyPrf.answer(PasskeyResult.PasskeyFailed("x")) shouldBe PasskeyResult.PasskeyFailed("x")
      PasskeyPrf.answer(PasskeyResult.Credential("not json, \"prf\"")) shouldBe PasskeyResult.Credential("not json, \"prf\"")
    }
  }
}
