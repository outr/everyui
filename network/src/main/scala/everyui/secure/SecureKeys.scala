package everyui.secure

import rapid.Task

/** Keys that seal bytes on the device (an end-to-end encrypted group's state, 66 KB to 2 MB), kept where the platform
  * keeps keys, the same calls on every platform: `seal` encrypts with AES-GCM under the 256-bit key `name` names, made
  * the first time it is used, and gives back the 12-byte nonce followed by the ciphertext and its 16-byte tag; `open`
  * gives the plaintext back, and fails where the bytes were sealed under another key, were changed or were cut short;
  * `forget` deletes the key, so nothing sealed under it can be opened again.
  *
  * Where the key is (`kind`): on the web a non-extractable CryptoKey in an IndexedDB database of EveryUI's own (Browser);
  * on Android a key in the Android keystore, in StrongBox where the device has one (Hardware where the key is in secure
  * hardware, else Os); on a desktop a random key per name in the system's store (the Secret Service on Linux, the
  * Keychain on macOS, DPAPI on Windows: Os), the sealing done in the process with it; on an iPhone, an iPad and an Apple
  * TV the same in the app's own Keychain (Os), readable once the device has been unlocked after a restart, never synced
  * and never moved to another device. Where no store is reachable (a Linux session with no Secret Service, a Roku, an Apple
  * app signed with no entitlements) every call fails and `kind` is Unavailable, unless the app sets `allowPlain`, and then
  * a desktop keeps the key in a file of the app's own with only its permissions round it (Plain). Never plain without the
  * app asking.
  *
  * A Secret Service that answers but has nowhere to keep a key counts as no store: its default keyring is locked or
  * missing and no prompt to unlock or make it can be shown (GNOME Keyring with no prompter on the bus), or a prompt it
  * was asked to show could not be (the Prompt call failed, it closed at once with no one to answer it, it went five
  * minutes unanswered) or the keyring could not be made. From then on, for the rest of the process, `kind` is
  * Unavailable and, with `allowPlain`, keys are kept plainly, the call that found it included. A prompt the person
  * dismissed fails only that call.
  *
  * Android decides `kind` from a real key: the first key loaded or made, or where there is none yet a probe key made as
  * a real one is (`everyui-sk-.probe`, which no name can collide with, a name never starting with '.') and deleted
  * again; the answer is kept for the process and only ever lowered, where a later key is kept less securely than the
  * first. `kindNow` waits for that off the thread that draws; `kind` answers what is known, waiting for the probe only
  * off the main thread (on it, at most two seconds, then Os with `kindProblem` saying it is not known yet).
  *
  * A name is 1 to 128 letters, digits, '.', '-' and '_', not starting with '.'; anything else fails the call. */
object SecureKeys {
  /** Whether a desktop with no key store reachable keeps keys in the app's own files (Plain), protected only by their
    * permissions; false by default, and then every call fails there. A choice for the device: a key kept plainly is not
    * moved into a store that comes later, nor one in a store into a file. */
  var allowPlain: Boolean = false

  /** The app's own name for its keys where they are kept for the whole of the person's account (a desktop's Secret
    * Service, Keychain and files), keeping them apart from another app's of the same names; "everyui" while "".
    * Set it once, before the first call, and never change it: keys kept under another name are not found. */
  var app: String = ""

  /** Where a desktop keeps its key files (Plain, and Windows' DPAPI-protected keys); while "", the app's own data
    * directory: `$XDG_DATA_HOME/<app>/secure-keys`, `~/Library/Application Support/<app>/secure-keys`,
    * `%LOCALAPPDATA%\<app>\secure-keys`. A spec sets its own. */
  var directory: String = ""

  /** A store of a spec's own in place of the desktop's (the desktop backends only). */
  private[everyui] var holder: Option[SecureKeyHolder] = None

  /** `plaintext` sealed under the key `name`, made the first time: the nonce (12 bytes), then the ciphertext and the
    * tag (16 bytes). */
  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] =
    if (valid(name)) SecureKeysBackend.seal(name, plaintext) else Task.error(badName(name))

  /** The plaintext `box` holds, as `seal` gave it; fails where it was not sealed under `name`'s key, was changed or is cut
    * short, and where there is no key `name`. */
  def open(name: String, box: Array[Byte]): Task[Array[Byte]] =
    if (valid(name)) SecureKeysBackend.open(name, box) else Task.error(badName(name))

  /** The key `name` deleted: nothing sealed under it can be opened again. */
  def forget(name: String): Task[Unit] =
    if (valid(name)) SecureKeysBackend.forget(name) else Task.error(badName(name))

  /** Where keys are kept here, now. It may ask the system (the session bus, the keystore): `kindNow` asks off the
    * thread that draws. */
  def kind: SecureKeyKind = SecureKeysBackend.kind

  /** `kind`, worked out inside the task: on Android once the keystore has answered for a real key (a probe key where
    * none is kept yet), on a desktop once the system's store has said whether it can keep a key. */
  def kindNow: Task[SecureKeyKind] = SecureKeysBackend.kindNow

  /** Why `kind` is what it is, where something stopped it being better: the platform's store answers but cannot keep a
    * key here (a Linux keyring that cannot be unlocked or made in this session), the keystore's security level could
    * not be read (Os) or it could make no key (Unavailable), the probe has not answered yet; None where nothing did. */
  def kindProblem: Option[String] = SecureKeysBackend.kindProblem

  /** Whether `name` may name a key. */
  def valid(name: String): Boolean = {
    var ok = name.length > 0 && name.length <= 128 && name.charAt(0) != '.'
    var i = 0
    while (ok && i < name.length) {
      val c = name.charAt(i)
      ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_'
      i += 1
    }
    ok
  }

  /** `app`, or "everyui" while it is "". */
  def appName: String = if (app.length > 0) app else "everyui"

  /** The failure of a call where no store is reachable and plain keys are not allowed. */
  private[everyui] def refused(where: String): SecureKeyException = new SecureKeyException("No key store is reachable " +
    "here (" + where + "), so nothing is sealed: set SecureKeys.allowPlain = true to keep keys in the app's own files, " +
    "protected only by their permissions")

  private def badName(name: String): SecureKeyException =
    new SecureKeyException("Not a key's name (1 to 128 letters, digits, '.', '-' and '_', not starting with '.'): " + name)
}
