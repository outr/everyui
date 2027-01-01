package everyui.passkey

import everyui.async.Task
import everyui.render.PasskeyAccess

/** Passkeys (WebAuthn): a credential made for the site, and signed in with, by the platform's own passkey manager.
  * The server makes the options (with its WebAuthn library) and verifies what comes back; the app hands one to the
  * other. Options are the JSON a server library writes for the browser, binary fields as base64url
  * (`PublicKeyCredentialCreationOptionsJSON`, `PublicKeyCredentialRequestOptionsJSON`), bare or under "publicKey".
  *
  * The web asks through `navigator.credentials`; Android through Credential Manager (androidx.credentials, which the
  * app adds: CONSUMING.md). The desktop (Qt and JavaFX), whose system has no passkeys for an app to ask, hands each
  * request to the person's browser on the app's own origin, at its passkey page (`browserPage`), and hears the answer
  * back on the loopback; `supported` there once the app names that page. An iPhone, an iPad and an Apple TV
  * ask AuthenticationServices, for a site that names the app (CONSUMING.md). A Roku has none.
  *
  * A request may also ask the passkey's PRF (WebAuthn's `prf` extension, a `PrfRequest`): a secret of 32 bytes for
  * each salt, the same each time for the same passkey and salt, which the app keeps from its server (it is taken out
  * of the credential's JSON) and derives its own keys from (`PasskeyResult.prf`).
  *
  * {{{
  *   Passkeys.get(optionsFromServer).map {
  *     case PasskeyResult.Credential(json) => verifyOnServer(json)
  *     case PasskeyResult.PasskeyCancelled => ()
  *     case other => showError(other.toString)
  *   }.start()
  * }}} */
object Passkeys {
  /** The address of the app's passkey page on its own origin (`everyui.seo.PasskeyPage`, served by the app's server:
    * "https://example.com/everyui-passkey"), where the desktop hands a request to the person's browser; "" (the
    * default) for none, and then the desktop has no passkeys. Every other platform asks its own and passes it by. */
  val browserPage: reactify.Var[String] = reactify.Var("")

  /** Whether this platform makes and signs in with passkeys. */
  def supported: Boolean = PasskeyAccess.supported()

  /** A new passkey for the account, from the server's registration (creation) options. Best started from a click.
    * With `prf` the passkey is asked whether it has a PRF (`PasskeyResult.prfEnabled`), and evaluated at its salts
    * where the platform evaluates it as it makes one (`PasskeyResult.prf`; many evaluate it only at a sign-in). */
  def create(options: String, prf: Option[PrfRequest] = None): Task[PasskeyResult] =
    Task.async[PasskeyResult](done => PasskeyAccess.create(options, prf, done))

  /** A sign-in with one of the site's passkeys, from the server's authentication (request) options: the platform asks
    * the person to choose one. Best started from a click. With `prf` the chosen passkey's PRF is evaluated at its
    * salts (`PasskeyResult.prf`: 32 bytes a salt, the same for the same passkey and salt), where the platform and the
    * authenticator have one; without one it signs in as ever, with `prf` None. */
  def get(options: String, prf: Option[PrfRequest] = None): Task[PasskeyResult] =
    Task.async[PasskeyResult](done => PasskeyAccess.get(options, prf, done))

  /** Whether the site's passkeys can be offered in a field's autofill here (`autofill`). */
  def autofillable: Task[Boolean] = Task.async[Boolean](done => PasskeyAccess.autofillable(done))

  /** A sign-in offered quietly in the autofill of the page's username field (a `TextInput` with `passkey` set): it
    * answers once the person chooses a passkey there, and stays open until then. Started as the sign-in shows, not from
    * a click. A `create` or `get` started meanwhile ends it (PasskeyCancelled), as does a second `autofill`: a page has
    * one request at a time, and each ends the one still waiting. `prf` as `get`'s. */
  def autofill(options: String, prf: Option[PrfRequest] = None): Task[PasskeyResult] =
    Task.async[PasskeyResult](done => PasskeyAccess.autofill(options, prf, done))
}
