package everyui.passkey

/** What a passkey's PRF gave (`PasskeyResult.prf`): 32 bytes for each salt asked, `second` where a second salt was
  * asked and the authenticator evaluated it. The same passkey and salt always give the same bytes, and nothing else
  * gives them, so they are a secret of the app's: never sent to its server (they are taken out of the credential's
  * JSON), and hashed with a label of the app's own (HKDF) before they are used as a key. Compared by reference, as
  * arrays are. */
case class PrfOutput(first: Array[Byte], second: Option[Array[Byte]])
