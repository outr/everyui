package everyui.secure

/** Keys kept plainly in the app's own files (`KeyFiles.place()`, `<name>.key`), protected by nothing but their
  * permissions: anyone who can read the person's files, or a copy of them, can open what they sealed. Used only where
  * the app set `SecureKeys.allowPlain` and no store of the system's is reachable. */
final class PlainKeys(files: KeyFiles) extends SecureKeyHolder {
  def kind: SecureKeyKind = SecureKeyKind.Plain
  def available: Boolean = true
  def load(name: String): Option[Array[Byte]] = files.read(name)
  def save(name: String, key: Array[Byte]): Unit = files.write(name, key)
  def delete(name: String): Unit = files.delete(name)
  /** Where its files are. */
  def directory: java.io.File = files.directory
}

object PlainKeys {
  /** A plain key's file's ending. */
  val Suffix: String = ".key"
}
