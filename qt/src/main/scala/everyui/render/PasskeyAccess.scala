package everyui.render

import everyui.passkey.{BrowserPasskeys, PasskeyPrf, PasskeyResult, PrfRequest}

/** Passkeys (`everyui.passkey.Passkeys`): the desktop's system has no passkeys for an app to ask (Linux none at all),
  * so each request is handed to the person's browser on the app's own origin (`BrowserPasskeys`), at the passkey page
  * the app names (`Passkeys.browserPage`), which runs the WebAuthn ceremony with the browser's platform passkeys, a
  * phone or a security key, and answers on the loopback. Unsupported until the app names that page. No autofill: the
  * person's browser offers its own. A PRF asked (`PrfRequest`) goes to the page in the options' JSON
  * (`extensions.prf`), where the browser evaluates it with the passkey, and its results come back in the answer's
  * body, never its address (`PasskeyPrf`). */
object PasskeyAccess {
  def supported(): Boolean = BrowserPasskeys.ready

  def create(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    BrowserPasskeys.start("create", PasskeyPrf.request(options, prf, creating = true), everyui.qt.Host.app,
      r => done(PasskeyPrf.answer(r)))

  def get(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    BrowserPasskeys.start("get", PasskeyPrf.request(options, prf, creating = false), everyui.qt.Host.app,
      r => done(PasskeyPrf.answer(r)))

  def autofillable(done: Boolean => Unit): Unit = done(false)

  def autofill(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    done(PasskeyResult.PasskeyUnsupported)
}
