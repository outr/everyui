package everyui.render

import everyui.passkey.{PasskeyPrf, PasskeyResult, PrfRequest}
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.typedarray.ArrayBuffer

/** Passkeys (`everyui.passkey.Passkeys`) through `navigator.credentials`: the server's options, JSON with base64url
  * fields, made into what `create` and `get` take (the browser's own `parse…OptionsFromJSON` where it has it), and the
  * credential answered as `toJSON()` writes it (written out field by field where the browser has no `toJSON`). A
  * request the person closes, lets time out, or that another request ends, is PasskeyCancelled. A page has one request
  * at a time, so each one ends the one still waiting (an autofill request, or a click's the person has not answered). */
object PasskeyAccess {
  // the request waiting for the person, ended by the next
  private var waiting: Option[js.Dynamic] = None

  private def credentials: js.Dynamic = dom.window.navigator.asInstanceOf[js.Dynamic].credentials

  private def publicKeyCredential: js.Dynamic = dom.window.asInstanceOf[js.Dynamic].PublicKeyCredential

  def supported(): Boolean = dom.window.asInstanceOf[js.Dynamic].isSecureContext.asInstanceOf[Boolean] &&
    js.typeOf(publicKeyCredential) == "function" && !js.isUndefined(credentials)

  def create(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    ask(PasskeyPrf.request(options, prf, creating = true), done) { json =>
      js.Dynamic.literal(publicKey = parsed(json, "parseCreationOptionsFromJSON", decodeCreation))
    }(credentials.create(_))

  def get(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    ask(PasskeyPrf.request(options, prf, creating = false), done) { json =>
      js.Dynamic.literal(publicKey = parsed(json, "parseRequestOptionsFromJSON", decodeRequest))
    }(credentials.get(_))

  def autofillable(done: Boolean => Unit): Unit =
    if (!supported() || js.typeOf(publicKeyCredential.isConditionalMediationAvailable) != "function") done(false)
    else publicKeyCredential.isConditionalMediationAvailable().asInstanceOf[js.Promise[Boolean]]
      .`then`[Unit]((available: Boolean) => done(available))
      .`catch`[Unit]((_: Any) => done(false))

  def autofill(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    autofillable { available =>
      if (!available) done(PasskeyResult.PasskeyUnsupported)
      else ask(PasskeyPrf.request(options, prf, creating = false), done) { json =>
        js.Dynamic.literal(publicKey = parsed(json, "parseRequestOptionsFromJSON", decodeRequest), mediation = "conditional")
      }(credentials.get(_))
    }

  /** The request made from `options` by `request` and started by `start`, answered once. The request waiting, if
    * any, is ended first: a page has one request at a time. */
  private def ask(options: String, done: PasskeyResult => Unit)
                 (request: js.Dynamic => js.Dynamic)(start: js.Dynamic => js.Any): Unit =
    if (!supported()) done(PasskeyResult.PasskeyUnsupported)
    else {
      waiting.foreach(w => w.abort())
      waiting = None
      val made = try Right(request(js.JSON.parse(options))) catch { case t: Throwable => Left(WebErrors.message(t)) }
      made match {
        case Left(why) => done(PasskeyResult.PasskeyFailed("Options not understood: " + why))
        case Right(req) =>
          val abort = js.Dynamic.newInstance(js.Dynamic.global.AbortController)()
          req.signal = abort.signal
          waiting = Some(abort)
          start(req).asInstanceOf[js.Promise[js.Dynamic]]
            .`then`[Unit] { (credential: js.Dynamic) =>
              if (waiting.exists(_ eq abort)) waiting = None
              done(if (credential == null) PasskeyResult.PasskeyCancelled
                else PasskeyPrf.answer(PasskeyResult.Credential(json(credential))))
            }
            .`catch`[Unit] { (e: Any) =>
              if (waiting.exists(_ eq abort)) waiting = None
              val kind = WebErrors.name(e)
              done(
                if (kind == "NotAllowedError" || kind == "AbortError") PasskeyResult.PasskeyCancelled
                else if (kind == "NotSupportedError") PasskeyResult.PasskeyUnsupported
                else PasskeyResult.PasskeyFailed(WebErrors.message(e)))
            }
      }
    }

  /** The options inside `json` (bare, or under "publicKey"), parsed by the browser's `parser` where it has one and
    * otherwise decoded here. The PRF's salts (`extensions.prf`) are decoded here on every browser, apart from its
    * parser, which not every browser that has one knows them by. */
  private def parsed(json: js.Dynamic, parser: String, decode: js.Dynamic => js.Dynamic): js.Dynamic = {
    val options = if (js.isUndefined(json.publicKey)) json else json.publicKey
    val prf = takePrf(options)
    val own = publicKeyCredential.selectDynamic(parser)
    val made = if (js.typeOf(own) == "function") publicKeyCredential.applyDynamic(parser)(options) else decode(options)
    prf.foreach { p =>
      if (absent(made.extensions)) made.extensions = js.Dynamic.literal()
      made.extensions.prf = prfInputs(p)
    }
    made
  }

  // the options' `extensions.prf`, taken out of them
  private def takePrf(options: js.Dynamic): Option[js.Dynamic] = {
    val extensions = options.extensions
    if (absent(extensions) || absent(extensions.prf)) None
    else {
      val prf = extensions.prf
      js.special.delete(extensions, "prf")
      Some(prf)
    }
  }

  // the prf extension's inputs with their salts as bytes: `eval`, and `evalByCredential` by the passkeys' ids
  private def prfInputs(prf: js.Dynamic): js.Dynamic = {
    val out = js.Dynamic.literal()
    if (!absent(prf.eval)) out.eval = prfValues(prf.eval)
    val by = prf.evalByCredential
    if (!absent(by)) {
      val decoded = js.Dynamic.literal()
      js.Object.keys(by.asInstanceOf[js.Object]).foreach(id => decoded.updateDynamic(id)(prfValues(by.selectDynamic(id))))
      out.evalByCredential = decoded
    }
    out
  }

  private def prfValues(values: js.Dynamic): js.Dynamic = {
    val out = js.Dynamic.literal(first = bytes(values.first))
    if (!absent(values.second)) out.second = bytes(values.second)
    out
  }

  private def absent(value: js.Dynamic): Boolean = js.isUndefined(value) || value == null

  private def decodeCreation(o: js.Dynamic): js.Dynamic = {
    o.challenge = bytes(o.challenge)
    o.user.id = bytes(o.user.id)
    decodeIds(o, "excludeCredentials")
    o
  }

  private def decodeRequest(o: js.Dynamic): js.Dynamic = {
    o.challenge = bytes(o.challenge)
    decodeIds(o, "allowCredentials")
    o
  }

  private def decodeIds(o: js.Dynamic, list: String): Unit = {
    val ids = o.selectDynamic(list)
    if (!js.isUndefined(ids)) ids.asInstanceOf[js.Array[js.Dynamic]].foreach(c => c.id = bytes(c.id))
  }

  /** The credential as JSON: the browser's own `toJSON()`, or the same written out here, with its PRF's answer as
    * base64url (`PasskeyPrf` reads it, and takes the results out before the app sees the JSON). */
  private def json(credential: js.Dynamic): String = js.JSON.stringify(withPrf(written(credential), credential))

  private def written(credential: js.Dynamic): js.Dynamic =
    if (js.typeOf(credential.toJSON) == "function") credential.toJSON()
    else {
      val r = credential.response
      val response = js.Dynamic.literal(clientDataJSON = text(r.clientDataJSON))
      if (!js.isUndefined(r.attestationObject)) {
        response.attestationObject = text(r.attestationObject)
        response.transports = if (js.typeOf(r.getTransports) == "function") r.getTransports() else js.Array()
        if (js.typeOf(r.getAuthenticatorData) == "function") response.authenticatorData = text(r.getAuthenticatorData())
        if (js.typeOf(r.getPublicKeyAlgorithm) == "function") response.publicKeyAlgorithm = r.getPublicKeyAlgorithm()
        if (js.typeOf(r.getPublicKey) == "function") {
          val key = r.getPublicKey()
          if (key != null) response.publicKey = text(key)
        }
      }
      else {
        response.authenticatorData = text(r.authenticatorData)
        response.signature = text(r.signature)
        response.userHandle = if (r.userHandle == null || js.isUndefined(r.userHandle)) null else text(r.userHandle)
      }
      js.Dynamic.literal(id = credential.id, rawId = text(credential.rawId), `type` = credential.`type`,
        authenticatorAttachment = if (js.isUndefined(credential.authenticatorAttachment)) null else credential.authenticatorAttachment,
        response = response, clientExtensionResults = credential.getClientExtensionResults())
    }

  // `out`'s clientExtensionResults.prf written from the browser's own (`enabled`, and its results' bytes as
  // base64url), in place of whatever `toJSON` made of them, as not every browser's writes them
  private def withPrf(out: js.Dynamic, credential: js.Dynamic): js.Dynamic = {
    val prf =
      if (js.typeOf(credential.getClientExtensionResults) == "function") credential.getClientExtensionResults().prf
      else js.undefined.asInstanceOf[js.Dynamic]
    if (!absent(prf)) {
      val said = js.Dynamic.literal()
      if (js.typeOf(prf.enabled) == "boolean") said.enabled = prf.enabled
      val results = prf.results
      if (!absent(results) && !absent(results.first)) {
        val r = js.Dynamic.literal(first = text(buffer(results.first)))
        if (!absent(results.second)) r.second = text(buffer(results.second))
        said.results = r
      }
      if (absent(out.clientExtensionResults)) out.clientExtensionResults = js.Dynamic.literal()
      out.clientExtensionResults.prf = said
    }
    out
  }

  // an ArrayBuffer, or the bytes a view of one (a Uint8Array) shows, as one of their own
  private def buffer(value: js.Dynamic): js.Dynamic =
    if (js.Dynamic.global.ArrayBuffer.isView(value).asInstanceOf[Boolean]) {
      val from = value.byteOffset.asInstanceOf[Int]
      value.buffer.slice(from, from + value.byteLength.asInstanceOf[Int])
    }
    else value

  private def bytes(value: js.Dynamic): ArrayBuffer = Base64Url.decode(value.asInstanceOf[String]).buffer

  private def text(buffer: js.Dynamic): String = Base64Url.encode(buffer.asInstanceOf[ArrayBuffer])
}
