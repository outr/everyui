package everyui.render

import everyui.passkey.{PasskeyResult, PrfRequest}

/** Passkeys (`everyui.passkey.Passkeys`): this platform has no passkey manager for an app to ask, so every request
  * answers at once that it is unsupported, and no PRF is asked. */
object PasskeyAccess {
  def supported(): Boolean = false

  def create(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    done(PasskeyResult.PasskeyUnsupported)

  def get(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    done(PasskeyResult.PasskeyUnsupported)

  def autofillable(done: Boolean => Unit): Unit = done(false)

  def autofill(options: String, prf: Option[PrfRequest], done: PasskeyResult => Unit): Unit =
    done(PasskeyResult.PasskeyUnsupported)
}
