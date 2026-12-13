package everyui.passkey

/** A credential that came with what its passkey's PRF said (`PasskeyPrf.answer`): its `json` as every credential's,
  * for the server, without the PRF's results, which are the app's alone and are here as `prf`. It matches
  * `PasskeyResult.Credential(json)` as any credential does, and equals one with the same JSON. */
final class PrfCredential(text: String, override val prf: Option[PrfOutput], override val prfEnabled: Option[Boolean])
  extends PasskeyResult.Credential(text)
