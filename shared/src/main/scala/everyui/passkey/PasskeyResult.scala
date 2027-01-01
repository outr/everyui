package everyui.passkey

/** How a passkey request (`Passkeys.create`, `Passkeys.get`, `Passkeys.autofill`) ended. Its cases' names are their
  * own (not "Cancelled"), since a Roku channel's type names are global. */
sealed trait PasskeyResult {
  /** What the passkey's PRF gave, where the request asked for it (a `PrfRequest`) and the platform and authenticator
    * evaluated it: 32 bytes for each salt, the same for the same passkey and salt. None otherwise, and never a failure
    * by itself: an authenticator without a PRF signs in as any other. */
  def prf: Option[PrfOutput] = None

  /** Whether a registration's passkey has a PRF (`extensions.prf.enabled`), where the platform says; None where it
    * says nothing, and on a sign-in. */
  def prfEnabled: Option[Boolean] = None
}

object PasskeyResult {
  /** The credential, as JSON in the form of the web's `PublicKeyCredential.toJSON()` (binary fields as base64url):
    * a registration's `response` has its `clientDataJSON` and `attestationObject`, an assertion's its
    * `clientDataJSON`, `authenticatorData`, `signature` and `userHandle`. What the server's WebAuthn library verifies.
    * It never has the PRF's results (`prf`): those are the app's, and are taken out of it. */
  case class Credential(json: String) extends PasskeyResult

  /** The person closed the request, or let it time out, or the app started another in its place. The platforms do not
    * tell these apart from "no passkey for this site here", on purpose, so a site cannot learn which accounts a person
    * has. */
  case object PasskeyCancelled extends PasskeyResult

  /** No passkeys on this platform (a desktop with no passkey page, a Roku, an Apple TV before tvOS 16, an
    * Android without Credential Manager), or not
    * in the way asked (autofill where it has none). */
  case object PasskeyUnsupported extends PasskeyResult

  /** Anything else, as the platform put it: options it would not take, a passkey already made for this account on
    * this authenticator ("InvalidStateError"), a site the app is not associated with. */
  case class PasskeyFailed(message: String) extends PasskeyResult
}
