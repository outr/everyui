package everyui.secure

import rapid.Task

/** The JVM's keys (the JavaFX desktop, Qt on the JVM, and the network module on its own): a random key per name kept by
  * the system's store and AES-GCM done here with it (`WrappedKeys`, javax.crypto). The store is the system's: on macOS
  * the Keychain (`MacKeychain`), on Windows DPAPI over a file (`DpapiKeys`), both through the FFM API and both unverified
  * on their systems; on Linux and the other Unix desktops the Secret Service over the session bus
  * (`SecretServiceKeys`), which is the UI layer's (it speaks D-Bus with the desktop's own client), found by its name
  * where the app has it: the network module on its own, with no UI layer, has none there, and keeps keys only plainly
  * where the app allows it. */
object SecureKeysBackend {
  private lazy val os: String = System.getProperty("os.name", "").toLowerCase
  private def mac: Boolean = os.startsWith("mac") || os.contains("darwin")
  private def windows: Boolean = os.startsWith("windows")

  // the desktop's Secret Service client, where the UI layer is on the class path (a native image is told of it:
  // META-INF/native-image/com.outr/everyui-secure-keys)
  private lazy val secretService: Option[SecureKeyHolder] =
    try Some(Class.forName("everyui.secure.SecretServiceKeys").getDeclaredConstructor().newInstance()
      .asInstanceOf[SecureKeyHolder])
    catch { case _: Throwable => None }

  private lazy val system: Option[SecureKeyHolder] =
    if (mac) Some(new MacKeychain)
    else if (windows) Some(new DpapiKeys)
    else secretService

  private lazy val keys = new WrappedKeys(() => system, JceGcm.seal, JceGcm.open,
    if (mac) "the Keychain did not answer" else if (windows) "DPAPI did not answer"
    else if (secretService.isEmpty) "no Secret Service client without EveryUI's UI layer"
    else "no Secret Service answers on the session bus")

  def kind: SecureKeyKind = keys.kind
  def kindNow: Task[SecureKeyKind] = Task(keys.kind)
  def kindProblem: Option[String] = keys.problem
  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] = Task(keys.seal(name, plaintext))
  def open(name: String, box: Array[Byte]): Task[Array[Byte]] = Task(keys.open(name, box))
  def forget(name: String): Task[Unit] = Task(keys.forget(name))
}
