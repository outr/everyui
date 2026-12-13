package everyui.seo

import java.nio.charset.StandardCharsets.UTF_8

/** The page on the app's own origin where an EveryUI desktop app's passkeys are made and used (`Passkeys.browserPage`,
  * `everyui.passkey.BrowserPasskeys`): the desktop opens it in the person's browser with the request in the address's
  * fragment (which no server sees), and it runs the WebAuthn ceremony there, on the app's origin, with whatever the
  * browser has (its platform's passkeys, a phone, a security key), then answers the app on the loopback
  * (`http://127.0.0.1:<port>/everyui-passkey`, the only place it answers). The credential carries the app's real
  * origin, so the server verifies it as it verifies the web app's.
  *
  * The server answers `path` (or a path of its own, which the app names) with `html` and `headers`: the page has no
  * other file, and asks nothing of the server.
  *
  * {{{
  *   PasskeyPage.answer(request.path) match {
  *     case Some(a) => respond(a.status, a.contentType, a.body, PasskeyPage.headers)
  *     case None => next
  *   }
  * }}} */
object PasskeyPage {
  /** Where the page is served by default: the app names its address (`Passkeys.browserPage`). */
  val path: String = "/everyui-passkey"

  /** The page's script: it reads the request from the fragment (and takes it out of the address), runs
    * `navigator.credentials.create` or `get` with the options (the browser's JSON parsers where it has them), and
    * answers the loopback with the credential's JSON (`toJSON()`, or written as it writes it), a cancel, or the
    * browser's error. A NotAllowedError (closed, timed out, or a browser that wants a click first) offers Try again.
    * The PRF's salts (`extensions.prf`) are decoded here, apart from the browser's parser, and its answer written with
    * its results as base64url; a credential that has them is posted to the loopback in a form's body, never put in an
    * address, which the browser would keep in its history. */
  val script: String =
    """(function () {
      |  "use strict";
      |  var el = function (id) { return document.getElementById(id); };
      |  function b64u(buffer) {
      |    var s = "", b = new Uint8Array(buffer);
      |    for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]);
      |    return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
      |  }
      |  function bytes(text) {
      |    var t = String(text).replace(/-/g, "+").replace(/_/g, "/");
      |    while (t.length % 4) t += "=";
      |    var s = atob(t), b = new Uint8Array(s.length);
      |    for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i);
      |    return b.buffer;
      |  }
      |  var request = null;
      |  try {
      |    var found = /(?:^|&)everyui=([^&]*)/.exec(location.hash.replace(/^#/, ""));
      |    request = JSON.parse(new TextDecoder().decode(bytes(found[1])));
      |  } catch (e) { request = null; }
      |  try { history.replaceState(null, "", location.pathname + location.search); } catch (e) {}
      |  var back = request && typeof request["return"] === "string" &&
      |    /^http:\/\/(127\.0\.0\.1|\[::1\]):[0-9]{1,5}\/everyui-passkey$/.test(request["return"]) ? request["return"] : null;
      |  if (!request || !back || typeof request.state !== "string" || typeof request.options !== "string" ||
      |      (request.mode !== "get" && request.mode !== "create")) {
      |    el("title").textContent = "This link is not complete.";
      |    return;
      |  }
      |  var words = request.words || {};
      |  function say(key, otherwise) { return typeof words[key] === "string" ? words[key] : otherwise; }
      |  var title = request.mode === "create" ? say("create", "Add a passkey") : say("signIn", "Sign in with a passkey");
      |  document.title = title;
      |  el("title").textContent = title;
      |  el("body").textContent = say("body", "");
      |  el("go").textContent = say("continue", "Continue");
      |  el("no").textContent = say("cancel", "Cancel");
      |  el("go").hidden = false;
      |  el("no").hidden = false;
      |  var done = false, busy = false;
      |  function answer(what) {
      |    if (done) return;
      |    done = true;
      |    el("go").disabled = true;
      |    el("no").disabled = true;
      |    location.replace(back + "?state=" + encodeURIComponent(request.state) + "&" + what);
      |  }
      |  function post(credential) {
      |    if (done) return;
      |    done = true;
      |    el("go").disabled = true;
      |    el("no").disabled = true;
      |    var f = document.createElement("form");
      |    f.method = "post";
      |    f.action = back;
      |    [["state", request.state], ["credential", credential]].forEach(function (field) {
      |      var i = document.createElement("input");
      |      i.type = "hidden";
      |      i.name = field[0];
      |      i.value = field[1];
      |      f.appendChild(i);
      |    });
      |    document.body.appendChild(f);
      |    f.submit();
      |  }
      |  function salts(v) {
      |    var s = { first: bytes(v.first) };
      |    if (v.second != null) s.second = bytes(v.second);
      |    return s;
      |  }
      |  function prfInputs(p) {
      |    var out = {};
      |    if (p.eval) out.eval = salts(p.eval);
      |    if (p.evalByCredential) {
      |      out.evalByCredential = {};
      |      Object.keys(p.evalByCredential).forEach(function (id) { out.evalByCredential[id] = salts(p.evalByCredential[id]); });
      |    }
      |    return out;
      |  }
      |  function options() {
      |    var o = JSON.parse(request.options);
      |    if (o && o.publicKey) o = o.publicKey;
      |    var prf = o && o.extensions && o.extensions.prf;
      |    if (prf) delete o.extensions.prf;
      |    var made = parsed(o);
      |    if (prf) {
      |      made.extensions = made.extensions || {};
      |      made.extensions.prf = prfInputs(prf);
      |    }
      |    return made;
      |  }
      |  function parsed(o) {
      |    var P = window.PublicKeyCredential;
      |    if (request.mode === "create") {
      |      if (P && typeof P.parseCreationOptionsFromJSON === "function") return P.parseCreationOptionsFromJSON(o);
      |      o.challenge = bytes(o.challenge);
      |      o.user.id = bytes(o.user.id);
      |      (o.excludeCredentials || []).forEach(function (c) { c.id = bytes(c.id); });
      |      return o;
      |    }
      |    if (P && typeof P.parseRequestOptionsFromJSON === "function") return P.parseRequestOptionsFromJSON(o);
      |    o.challenge = bytes(o.challenge);
      |    (o.allowCredentials || []).forEach(function (c) { c.id = bytes(c.id); });
      |    return o;
      |  }
      |  function written(c) {
      |    var out = json(c), raw = typeof c.getClientExtensionResults === "function" ? c.getClientExtensionResults() : {};
      |    if (raw && raw.prf) {
      |      var p = {};
      |      if (typeof raw.prf.enabled === "boolean") p.enabled = raw.prf.enabled;
      |      if (raw.prf.results && raw.prf.results.first) {
      |        p.results = { first: b64u(raw.prf.results.first) };
      |        if (raw.prf.results.second) p.results.second = b64u(raw.prf.results.second);
      |      }
      |      out.clientExtensionResults = out.clientExtensionResults || {};
      |      out.clientExtensionResults.prf = p;
      |    }
      |    return out;
      |  }
      |  function json(c) {
      |    if (typeof c.toJSON === "function") { try { return c.toJSON(); } catch (e) {} }
      |    var r = c.response, out = { id: c.id, rawId: b64u(c.rawId), type: c.type,
      |      authenticatorAttachment: c.authenticatorAttachment || null,
      |      clientExtensionResults: typeof c.getClientExtensionResults === "function" ? c.getClientExtensionResults() : {},
      |      response: { clientDataJSON: b64u(r.clientDataJSON) } };
      |    if (r.attestationObject) {
      |      out.response.attestationObject = b64u(r.attestationObject);
      |      if (typeof r.getTransports === "function") out.response.transports = r.getTransports();
      |      if (typeof r.getPublicKeyAlgorithm === "function") out.response.publicKeyAlgorithm = r.getPublicKeyAlgorithm();
      |      if (typeof r.getPublicKey === "function") { var k = r.getPublicKey(); if (k) out.response.publicKey = b64u(k); }
      |      if (typeof r.getAuthenticatorData === "function") out.response.authenticatorData = b64u(r.getAuthenticatorData());
      |    } else {
      |      out.response.authenticatorData = b64u(r.authenticatorData);
      |      out.response.signature = b64u(r.signature);
      |      out.response.userHandle = r.userHandle ? b64u(r.userHandle) : null;
      |    }
      |    return out;
      |  }
      |  function run() {
      |    if (busy || done) return;
      |    busy = true;
      |    el("go").disabled = true;
      |    el("error").textContent = "";
      |    var publicKey;
      |    try { publicKey = options(); } catch (e) { answer("error=" + encodeURIComponent("TypeError: " + e.message)); return; }
      |    var asked = request.mode === "create" ? navigator.credentials.create({ publicKey: publicKey })
      |      : navigator.credentials.get({ publicKey: publicKey });
      |    asked.then(function (c) {
      |      if (!c) throw { name: "NotAllowedError", message: "" };
      |      var out = written(c), credential = b64u(new TextEncoder().encode(JSON.stringify(out)));
      |      var prf = out.clientExtensionResults && out.clientExtensionResults.prf;
      |      if (prf && prf.results) post(credential); else answer("credential=" + credential);
      |    }).catch(function (e) {
      |      busy = false;
      |      var name = e && e.name ? String(e.name) : "Error";
      |      if (name === "NotAllowedError" || name === "AbortError") {
      |        el("error").textContent = say("failed", "");
      |        el("go").textContent = say("retry", "Try again");
      |        el("go").disabled = false;
      |      } else answer("error=" + encodeURIComponent(name + ": " + (e && e.message ? e.message : "")));
      |    });
      |  }
      |  el("go").addEventListener("click", run);
      |  el("no").addEventListener("click", function () { answer("cancelled=1"); });
      |  run();
      |})();""".stripMargin

  /** The page: its words come with the request, in the app's language. */
  val html: String =
    "<!doctype html>\n<html><head><meta charset=\"utf-8\">" +
      "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
      "<meta name=\"referrer\" content=\"no-referrer\"><title>Passkey</title>" +
      "<style>body{font-family:system-ui,sans-serif;max-width:32em;margin:4em auto;padding:0 1em;line-height:1.5}" +
      "button{font:inherit;padding:.5em 1.2em;margin:.5em .5em 0 0}#error{color:#b3261e}</style></head>\n" +
      "<body><h1 id=\"title\"></h1><p id=\"body\"></p><p id=\"error\" role=\"alert\"></p>" +
      "<p><button id=\"go\" hidden></button><button id=\"no\" hidden></button></p>\n<script>" + script +
      "</script></body></html>\n"

  /** The headers to serve it with: nothing cached, no referrer, never framed, and nothing run but its own script
    * (by its hash), which reaches nothing (it answers the app by a navigation, or by a form posted to the loopback,
    * the only place a form may go). */
  def headers: List[(String, String)] = List(
    "Content-Security-Policy" -> ("default-src 'none'; script-src '" + scriptHash + "'; style-src 'unsafe-inline'; " +
      "connect-src 'none'; form-action http://127.0.0.1:*; base-uri 'none'; frame-ancestors 'none'"),
    "Cache-Control" -> "no-store",
    "Referrer-Policy" -> "no-referrer",
    "X-Content-Type-Options" -> "nosniff")

  /** The script's hash, as a Content-Security-Policy names it. */
  lazy val scriptHash: String =
    "sha256-" + java.util.Base64.getEncoder.encodeToString(
      java.security.MessageDigest.getInstance("SHA-256").digest(script.getBytes(UTF_8)))

  /** The page for a request of `path` (`PasskeyPage.path`, or `at`), served as HTML; None for any other path. */
  def answer(path: String, at: String = PasskeyPage.path): Option[WellKnownAnswer] =
    if (path.takeWhile(_ != '?') != at) None else Some(WellKnownAnswer(200, "text/html; charset=utf-8", html))
}
