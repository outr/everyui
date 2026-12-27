package everyui.secure

import everyui.tvos.{uiSeal, uiSealForget, uiSealUsable, uiUnseal}
import rapid.Task

/** An Apple device's keys (swift/runtime/SealRuntime.swift): a random 256-bit key a name, a generic password of the
  * app's in the Keychain, readable once the device has been unlocked after a restart, never moved to another device and
  * never synced; the sealing done in the process with it, off the main thread. An app the Keychain refuses (signed with
  * no entitlements) keeps none, and every call fails: `allowPlain` is the desktops' alone. */
object SecureKeysBackend {
  // what the runtime answers beside the Keychain's own statuses
  private val NotOpened = 1
  private val NoKey = 2
  private val NotSealed = 3

  private lazy val usable: Int = uiSealUsable()

  // (a locked device's Keychain is there all the same)
  def kind: SecureKeyKind =
    if (usable == 0 || usable == KeychainStatus.InteractionNotAllowed) SecureKeyKind.Os else SecureKeyKind.Unavailable
  def kindNow: Task[SecureKeyKind] = Task(kind)
  def kindProblem: Option[String] =
    if (kind == SecureKeyKind.Os) None else Some(failure("be used", usable).getMessage)

  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] =
    asked("keep the key " + name, name, done => uiSeal(name, plaintext, done))

  def open(name: String, box: Array[Byte]): Task[Array[Byte]] =
    if (box.length < 28) Task.error(new SecureKeyException("Not sealed bytes: " + box.length.toString +
      " bytes is shorter than a nonce and a tag"))
    else asked("read the key " + name, name, done => uiUnseal(name, box, done))

  def forget(name: String): Task[Unit] =
    asked("delete the key " + name, name, done => uiSealForget(name, done)).map(_ => ())

  private def asked(what: String, name: String, ask: ((Int, Array[Byte]) => Unit) => Unit): Task[Array[Byte]] = Task.defer {
    val done = Task.completable[Array[Byte]]
    ask((status, bytes) => {
      if (status == 0) done.success(bytes)
      else if (status == NotOpened) done.failure(new SecureKeyException("The bytes do not open under the key " + name +
        ": sealed under another key, changed, or cut short"))
      else if (status == NoKey) done.failure(new SecureKeyException("There is no key " + name +
        " (the Keychain): nothing sealed under it can be opened"))
      else if (status == NotSealed) done.failure(new SecureKeyException("The bytes could not be sealed under the key " + name))
      else done.failure(failure(what, status))
    })
    done
  }

  // the shared words but for the one that means something else here
  private def failure(what: String, status: Int): SecureKeyException =
    if (status == KeychainStatus.InteractionNotAllowed) new SecureKeyException("The Keychain could not " + what +
      " (OSStatus " + status.toString + "): the device has not been unlocked since it started")
    else KeychainStatus.failure(what, status)
}
