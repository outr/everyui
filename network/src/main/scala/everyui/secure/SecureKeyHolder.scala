package everyui.secure

/** Where a desktop keeps the 256-bit key each name seals under (the JavaFX desktop's and Qt's backends): the Secret
  * Service, the Keychain, DPAPI over a file, or a plain file. The sealing itself is done in the process with the key
  * it hands back. Each call may wait on the system (a keyring's prompt to unlock it) and is made off the thread that
  * draws; each throws where the store refuses. */
trait SecureKeyHolder {
  /** What kind of store it is. */
  def kind: SecureKeyKind
  /** Whether it can keep a key now (its service answers with somewhere to keep one, its library is there). */
  def available: Boolean
  /** Why it cannot, where `available` is false and it can say (a keyring with nothing unlocked and no prompt that can
    * show); None by default. */
  def problem: Option[String] = None
  /** The key kept under `name`, a copy; None where none is kept. */
  def load(name: String): Option[Array[Byte]]
  /** `key` kept under `name`, in place of any kept there before. */
  def save(name: String, key: Array[Byte]): Unit
  /** The key under `name` deleted, where there is one. */
  def delete(name: String): Unit
}
