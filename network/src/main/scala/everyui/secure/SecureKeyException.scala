package everyui.secure

/** Why a `SecureKeys` call failed: no key store reachable here, a key the person kept locked, or bytes that do not open
  * (not sealed under that key, changed, or cut short). The message says which. */
class SecureKeyException(message: String) extends RuntimeException(message)
