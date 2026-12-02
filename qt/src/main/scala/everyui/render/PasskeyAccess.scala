package everyui.render

import everyui.passkey.{BrowserPasskeys, PasskeyResult}

/** Passkeys (`everyui.passkey.Passkeys`): the desktop's system has no passkeys for an app to ask (Linux none at all),
  * so each request is handed to the person's browser on the app's own origin (`BrowserPasskeys`), at the passkey page
  * the app names (`Passkeys.browserPage`), which runs the WebAuthn ceremony with the browser's platform passkeys, a
  * phone or a security key, and answers on the loopback. Unsupported until the app names that page. No autofill: the
  * person's browser offers its own. */
object PasskeyAccess {
  def supported(): Boolean = BrowserPasskeys.ready

  def create(options: String, done: PasskeyResult => Unit): Unit = BrowserPasskeys.start("create", options, everyui.qt.Host.app, done)

  def get(options: String, done: PasskeyResult => Unit): Unit = BrowserPasskeys.start("get", options, everyui.qt.Host.app, done)

  def autofillable(done: Boolean => Unit): Unit = done(false)

  def autofill(options: String, done: PasskeyResult => Unit): Unit = done(PasskeyResult.PasskeyUnsupported)
}
