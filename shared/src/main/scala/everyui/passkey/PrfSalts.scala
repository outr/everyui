package everyui.passkey

/** The salts a passkey's PRF is evaluated at (WebAuthn's `prf` extension): `first`, and a `second` where the app wants
  * two outputs at once (the one it uses now and the next, as a key is rotated). Any length; the platform hashes each
  * with WebAuthn's own label before the authenticator sees it, so a salt is never the authenticator's raw input. The
  * same credential and salt always give the same output. Compared by reference, as arrays are. */
case class PrfSalts(first: Array[Byte], second: Option[Array[Byte]] = None)
