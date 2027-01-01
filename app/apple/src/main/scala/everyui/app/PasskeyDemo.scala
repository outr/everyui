package everyui.app

import everyui.async.Task
import everyui.auth.{SignIn, SignInCallback, SignInPage}
import everyui.component.{Button, Column, TextInput, TextView}
import everyui.component.types.Autofill
import everyui.passkey.{PasskeyResult, Passkeys, PrfRequest}
import everyui.render.Platform
import everyui.ui

/** Passkeys and signing in at another site on an Apple device. As it starts it asks for three passkeys the options of
  * which cannot be asked with, each logged as `passkeys: refused <which> ok` or `failed`, which needs no person and no
  * site. Then by hand: with `rp=<domain>`, a site whose apple-app-site-association names this app, a passkey made,
  * signed in with (its PRF evaluated at a salt that never changes, logged as the same as the last time or not) and
  * offered over the username field's keyboard; and with `page=<address>`, that page in the system's sheet for signing
  * in, closed by the app after `close=<seconds>` (20), or waited on for the app's scheme. What came is logged by its
  * kind alone, never a credential or an address. */
object PasskeyDemo {
  private val rp = Platform.launchArg("rp")
  private val page = Platform.launchArg("page")
  private val said = new TextView
  private var last: Option[Array[Byte]] = None

  def run(): Unit = {
    Platform.log("passkeys: supported " + Passkeys.supported.toString + " signin " + SignIn.supported.toString)
    val username = new TextInput("Username", width = 260.0) {
      autofill @= Some(Autofill.Username)
      passkey @= true
    }
    said.content @= "Nothing asked yet"
    val column = Column(spacing = 12.0)(
      username,
      new Button("Create a passkey", () =>
        Passkeys.create(creation(rp, "-7"), Some(PrfRequest.enabledOnly)).map(r => told("create", r)).start()),
      new Button("Sign in with a passkey", () =>
        Passkeys.get(request(rp), Some(PrfRequest.salts(salt))).map(r => told("get", r)).start()),
      new Button("Offer in autofill", () => Passkeys.autofill(request(rp)).map(r => told("autofill", r)).start()),
      new Button("Open the page", () => show()),
      new Button("Open the page and wait for the app's scheme", () => comeBack()),
      said)
    column.position.left @= 40.0
    column.position.top @= 40.0
    ui.children += column
    refused("no site", "no rpId", Passkeys.get(request("")))
    refused("no JSON", "not a JSON object", Passkeys.get("nothing"))
    refused("no key it has", "NotSupportedError", Passkeys.create(creation("example.com", "-257")))
  }

  private def refused(name: String, why: String, asked: Task[PasskeyResult]): Unit = asked.map { r =>
    val good = r match {
      case PasskeyResult.PasskeyFailed(words) => words.contains(why)
      case _ => false
    }
    Platform.log("passkeys: refused " + name + (if (good) " ok" else " failed"))
  }.start()

  private def told(what: String, r: PasskeyResult): Unit = say(what + " " + (r match {
    case PasskeyResult.Credential(_) => "ok, " + prf(r)
    case PasskeyResult.PasskeyCancelled => "cancelled"
    case PasskeyResult.PasskeyUnsupported => "unsupported"
    case PasskeyResult.PasskeyFailed(words) => "failed: " + words
  }))

  private def prf(r: PasskeyResult): String = r.prf match {
    case Some(out) =>
      val words = last match {
        case Some(before) => if (same(before, out.first)) "the PRF as before" else "the PRF not as before"
        case None => "a PRF of " + out.first.length.toString + " bytes"
      }
      last = Some(out.first)
      words
    case None => r.prfEnabled match {
      case Some(has) => "a PRF: " + has.toString
      case None => "no PRF"
    }
  }

  private def show(): Unit = {
    val shown: SignInPage = SignIn.show()(Task.pure(page))
    shown.closed.attach(c => if (c) say("page closed"))
    if (shown.closed()) say("page not shown")
    Platform.after(Platform.launchArg("close").toDoubleOption.getOrElse(20.0), () => shown.close())
  }

  private def comeBack(): Unit =
    SignIn.signInWith(SignInCallback(scheme = "com.outr.everyui"))(_ => Task.pure(page)).map { ended =>
      say(if (ended.nonEmpty) "page came back" else "page did not come back")
    }.start()

  private def say(words: String): Unit = {
    said.content @= words
    Platform.log("passkeys: " + words)
  }

  // options as a server's WebAuthn library writes them, with a challenge of this app's own that nothing verifies
  private def creation(site: String, algorithm: String): String =
    "{\"challenge\":\"" + random() + "\",\"rp\":{\"name\":\"EveryUI\",\"id\":\"" + site + "\"}," +
      "\"user\":{\"id\":\"ZXZlcnl1aS1kZW1v\",\"name\":\"demo@everyui.com\",\"displayName\":\"Demo\"}," +
      "\"pubKeyCredParams\":[{\"type\":\"public-key\",\"alg\":" + algorithm + "}]," +
      "\"authenticatorSelection\":{\"residentKey\":\"required\",\"userVerification\":\"preferred\"}}"

  private def request(site: String): String = "{\"challenge\":\"" + random() + "\",\"userVerification\":\"preferred\"" +
    (if (site.isEmpty) "" else ",\"rpId\":\"" + site + "\"") + "}"

  // 32 bytes, near enough, as base64url
  private def random(): String = {
    val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    var out = ""
    var i = 0
    while (i < 40) {
      out = out + letters.charAt((Platform.random() * 64.0).toInt).toString
      i += 1
    }
    out
  }

  private def salt: Array[Byte] = {
    val all = new Array[Byte](32)
    var i = 0
    while (i < all.length) {
      all(i) = (i + 1).toByte
      i += 1
    }
    all
  }

  private def same(a: Array[Byte], b: Array[Byte]): Boolean = {
    var good = a.length == b.length
    var i = 0
    while (good && i < a.length) {
      good = a(i) == b(i)
      i += 1
    }
    good
  }
}
