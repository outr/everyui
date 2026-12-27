package everyui.secure

import rapid.Task

/** A Roku keeps no keys: its registry is plain, and no cipher is reached through the compiler, so
  * every call fails, `allowPlain` or not, and the kind is Unavailable. */
object SecureKeysBackend {
  def kind: SecureKeyKind = SecureKeyKind.Unavailable
  def kindNow: Task[SecureKeyKind] = Task.pure(kind)
  def kindProblem: Option[String] = Some("this platform keeps none")
  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] = Task.error(SecureKeys.refused("this platform keeps none"))
  def open(name: String, box: Array[Byte]): Task[Array[Byte]] = Task.error(SecureKeys.refused("this platform keeps none"))
  def forget(name: String): Task[Unit] = Task.error(SecureKeys.refused("this platform keeps none"))
}
