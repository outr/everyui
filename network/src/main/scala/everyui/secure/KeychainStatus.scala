package everyui.secure

/** The macOS Keychain's failures in words, the JVM's (`MacKeychain`) and Scala Native's (`QtKeychain`) the same: the
  * OSStatus a SecItem call answered, kept in the message as its number, and what it means for the person. The common
  * ones first among them errSecInteractionNotAllowed, which a process outside the person's desktop session (started
  * over ssh) gets from the login keychain whatever it asks. */
object KeychainStatus {
  val InteractionNotAllowed: Int = -25308   // errSecInteractionNotAllowed
  val ItemNotFound: Int = -25300            // errSecItemNotFound
  val AuthFailed: Int = -25293              // errSecAuthFailed
  val UserCanceled: Int = -128              // errSecUserCanceled
  val NotAvailable: Int = -25291            // errSecNotAvailable: no keychain is available
  val NoSuchKeychain: Int = -25294          // errSecNoSuchKeychain
  val NoDefaultKeychain: Int = -25307       // errSecNoDefaultKeychain
  val DuplicateItem: Int = -25299           // errSecDuplicateItem
  val MissingEntitlement: Int = -34018      // errSecMissingEntitlement
  val Unimplemented: Int = -4               // errSecUnimplemented

  /** What `status` means, where it is one of the common ones. */
  def words(status: Int): Option[String] = status match {
    case InteractionNotAllowed => Some("the Keychain can't be used from this session (no signed-in desktop session)")
    case ItemNotFound => Some("the Keychain has no such item")
    case AuthFailed => Some("the Keychain refused the password given, or access was not allowed")
    case UserCanceled => Some("the person canceled the Keychain's request")
    case NotAvailable => Some("no keychain is available")
    case NoSuchKeychain => Some("the keychain does not exist")
    case NoDefaultKeychain => Some("there is no default keychain")
    case DuplicateItem => Some("the Keychain already has the item")
    case MissingEntitlement => Some("the app is not entitled to the keychain it asked for")
    case Unimplemented => Some("there is no Keychain on this system")
    case _ => None
  }

  /** The failure of `what` ("keep the key k"), with the status's number and, where it is a common one, its words. */
  def failure(what: String, status: Int): SecureKeyException = new SecureKeyException("The Keychain could not " + what +
    " (OSStatus " + status + ")" + words(status).fold("")(w => ": " + w))
}
