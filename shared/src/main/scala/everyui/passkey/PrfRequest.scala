package everyui.passkey

/** What a passkey request asks of the authenticator's PRF (`Passkeys.create`, `Passkeys.get`, `Passkeys.autofill`):
  * `eval`, the salts evaluated whichever passkey the person chooses, and `byCredential`, salts of their own for
  * particular passkeys (by their base64url ids, as the options' `allowCredentials` name them), which take the place of
  * `eval` for those. Neither, `PrfRequest.enabledOnly`, asks a registration only whether the passkey has a PRF
  * (`PasskeyResult.prfEnabled`). A registration takes no `byCredential` (there is no passkey yet); it is left out. */
case class PrfRequest(eval: Option[PrfSalts] = None, byCredential: Map[String, PrfSalts] = Map.empty)

object PrfRequest {
  /** The PRF evaluated at `first` (and `second`), whichever passkey the person chooses. */
  def salts(first: Array[Byte], second: Option[Array[Byte]] = None): PrfRequest =
    PrfRequest(eval = Some(PrfSalts(first, second)))

  /** A registration asked only whether its passkey has a PRF, with nothing evaluated. */
  val enabledOnly: PrfRequest = PrfRequest()
}
