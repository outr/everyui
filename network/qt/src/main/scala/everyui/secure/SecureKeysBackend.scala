package everyui.secure

import rapid.Task

/** The Qt backend's keys on Scala Native: a random key per name kept by the system's store, and AES-GCM done here with
  * it in plain Scala (`WrappedKeys`, `AesGcm`: Scala Native has no javax.crypto). The store is the one the Qt layer says
  * its system has (`eui_secure_store_kind`): the Keychain on macOS (`QtKeychain`) and DPAPI over a file on Windows
  * (`QtDpapiKeys`), both through the layer's C++ and both unverified on their systems; elsewhere the Secret Service on
  * the session bus (`SecretServiceKeys`, with the tray's D-Bus client). */
object SecureKeysBackend {
  private lazy val store: Int = everyui.qt.Lib.eui_secure_store_kind()

  private lazy val system: Option[SecureKeyHolder] = store match {
    case 1 => Some(new QtKeychain)
    case 2 => Some(new QtDpapiKeys)
    case _ => Some(new SecretServiceKeys())
  }

  private lazy val keys = new WrappedKeys(() => system, (k, n, p) => AesGcm.seal(k, n, p), (k, b) => AesGcm.open(k, b),
    if (store == 1) "the Keychain did not answer" else if (store == 2) "DPAPI did not answer"
    else "no Secret Service answers on the session bus")

  def kind: SecureKeyKind = keys.kind
  def kindNow: Task[SecureKeyKind] = Task(keys.kind)
  def kindProblem: Option[String] = keys.problem
  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] = Task(keys.seal(name, plaintext))
  def open(name: String, box: Array[Byte]): Task[Array[Byte]] = Task(keys.open(name, box))
  def forget(name: String): Task[Unit] = Task(keys.forget(name))
}
