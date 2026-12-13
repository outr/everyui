package everyui.secure

import rapid.Task

/** A Roku and an Apple television keep no sealed records (`SealedStore`): every call fails, saying so, rather than
  * keeping anything at all, sealed or plain. */
object SealedBackend {
  def write(store: String, id: String, box: Array[Byte]): Task[Unit] = Task.error(unsupported())
  def read(store: String, id: String): Task[Option[Array[Byte]]] = Task.error(unsupported())
  def delete(store: String, id: String): Task[Unit] = Task.error(unsupported())
  def ids(store: String): Task[List[String]] = Task.error(unsupported())
  def clear(store: String): Task[Unit] = Task.error(unsupported())

  private def unsupported(): Throwable =
    new RuntimeException("Sealed records are not kept on a Roku or an Apple television (SealedStore)")
}
