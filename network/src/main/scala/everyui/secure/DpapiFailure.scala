package everyui.secure

/** Windows' DPAPI failures in words, the JVM's (`DpapiKeys`) and Scala Native's (`QtDpapiKeys`) the same: the error
  * GetLastError gave after CryptProtectData or CryptUnprotectData, as its number and the system's own text for it
  * (FormatMessage), and what it means. Protecting fails where the account's DPAPI master key cannot be reached, which
  * is the case in a session with no signed-in profile (an OpenSSH logon by key, a service with no profile loaded):
  * that is said as such. Only an unprotect that fails as another account's or another machine's bytes do is said
  * to be one. */
object DpapiFailure {
  val FileNotFound: Int = 2                         // ERROR_FILE_NOT_FOUND: the master key's file is not reachable
  val PathNotFound: Int = 3                         // ERROR_PATH_NOT_FOUND
  val AccessDenied: Int = 5                         // ERROR_ACCESS_DENIED
  val InvalidData: Int = 13                         // ERROR_INVALID_DATA: the bytes are not this account's
  val NoSuchLogonSession: Int = 1312                // ERROR_NO_SUCH_LOGON_SESSION
  val BadKeyState: Int = 0x8009000B                 // NTE_BAD_KEY_STATE
  val NoKey: Int = 0x8009000D                       // NTE_NO_KEY
  val DelegationRequired: Int = 0x80090345          // SEC_E_DELEGATION_REQUIRED: a logon with no credentials to use

  /** The errors a session gets where the account's master key is out of its reach (no signed-in profile). */
  private def noProfile(code: Int): Boolean = code match {
    case FileNotFound | PathNotFound | AccessDenied | NoSuchLogonSession | BadKeyState | NoKey | DelegationRequired =>
      true| PathNotFound | AccessDenied | NoSuchLogonSession | BadKeyState | NoKey | DelegationRequired => true
    case _ => false
  }

  /** An error's number as Windows writes it: a Win32 error in decimal, an HRESULT in hex. */
  def number(code: Int): String =
    if ((code & 0xffff0000) == 0) code.toString
    else {
      // by hand, not String.format: the shared sources are compiled for every platform
      val digits = "0123456789ABCDEF"
      var out = "0x"
      var i = 7
      while (i >= 0) {
        out = out + digits.charAt((code >>> (i * 4)) & 0xf)
        i -= 1
      }
      out
    }

  /** Why DPAPI refused, from its error and the system's text for it ("" where there is none). */
  def message(protect: Boolean, code: Int, text: String): String = {
    val error = "error " + number(code) + (if (text.trim.nonEmpty) ": " + text.trim else "")
    if (protect) {
      if (noProfile(code)) "DPAPI could not protect a key: the account's DPAPI keys aren't available in this session " +
        "(no signed-in profile) (" + error + ")"
      else "DPAPI could not protect a key (" + error + ")"
    }
    else if (code == InvalidData) "DPAPI could not unprotect the key: it was protected by another account's, or " +
      "another machine's, DPAPI keys (" + error + ")"
    else if (code == BadKeyState) "DPAPI could not unprotect the key: it was protected by another account's, or " +
      "another machine's, DPAPI keys, or the account's aren't available in this session (" + error + ")"
    else if (noProfile(code)) "DPAPI could not unprotect the key: the account's DPAPI keys aren't available in this " +
      "session (no signed-in profile) (" + error + ")"
    else "DPAPI could not unprotect the key (" + error + ")"
  }

  /** `message` as the call's failure. */
  def failure(protect: Boolean, code: Int, text: String): SecureKeyException =
    new SecureKeyException(message(protect, code, text))
}
