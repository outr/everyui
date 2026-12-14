package everyui.secure

/** What an Android keystore key's security level makes `SecureKeys.kind`, apart from Android so a JVM spec checks it:
  * KeyInfo's `getSecurityLevel` from API 31 (KeyProperties' constants, the same numbers here), `isInsideSecureHardware`
  * before. StrongBox and the trusted environment are Hardware, and so is "unknown but secure"; software is Os; a level
  * the keystore calls unknown, or one this does not know, is Os with the reason kept for `kindProblem`. And of two
  * answers, the lower: the kind is kept for the process and only ever lowered by a key kept less securely than the
  * first (StrongBox refusing one key, say), never raised. */
object KeystoreLevel {
  val UnknownSecure: Int = -2       // KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE
  val Unknown: Int = -1             // KeyProperties.SECURITY_LEVEL_UNKNOWN
  val Software: Int = 0             // KeyProperties.SECURITY_LEVEL_SOFTWARE
  val TrustedEnvironment: Int = 1   // KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
  val StrongBox: Int = 2            // KeyProperties.SECURITY_LEVEL_STRONGBOX

  /** The kind a key of `level` (API 31 on) is kept at, and the problem, where its level said nothing sure. */
  def kind(level: Int): (SecureKeyKind, Option[String]) = level match {
    case StrongBox | TrustedEnvironment | UnknownSecure => (SecureKeyKind.Hardware, None)
    case Software => (SecureKeyKind.Os, None)
    case Unknown => (SecureKeyKind.Os, Some("the keystore gives its key's security level as unknown"))
    case other => (SecureKeyKind.Os, Some("the keystore gives its key a security level EveryUI does not know: " + other))
  }

  /** The kind a key is kept at before API 31, from `isInsideSecureHardware`. */
  def kindBefore31(insideSecureHardware: Boolean): SecureKeyKind =
    if (insideSecureHardware) SecureKeyKind.Hardware else SecureKeyKind.Os

  /** How securely a kind keeps a key: Hardware above Os, everything else below both. */
  def rank(kind: SecureKeyKind): Int = kind match {
    case SecureKeyKind.Hardware => 2
    case SecureKeyKind.Os => 1
    case _ => 0
  }

  /** The kind to answer from now on, `known` the answer so far and `key` what a key just made or loaded is kept at: the
    * first answer, or the lower of the two; a real key's level in place of Unavailable (the keystore that could make no
    * probe key has made one since). */
  def next(known: Option[SecureKeyKind], key: SecureKeyKind): SecureKeyKind = known match {
    case None => key
    case Some(SecureKeyKind.Unavailable) => key
    case Some(k) => if (rank(key) < rank(k)) key else k
  }
}
