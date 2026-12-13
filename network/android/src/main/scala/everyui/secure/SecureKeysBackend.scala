package everyui.secure

import android.os.Build
import android.security.keystore.{KeyGenParameterSpec, KeyInfo, KeyProperties, StrongBoxUnavailableException}
import rapid.Task

import java.security.KeyStore
import java.util.concurrent.{ConcurrentHashMap, Executors}
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.{AEADBadTagException, Cipher, KeyGenerator, SecretKey, SecretKeyFactory}

/** Android's keys: an AES-GCM key of 256 bits a name in the Android keystore (alias `everyui-sk-<name>`), made in
  * StrongBox where the device has one (API 28 on, falling back to the keystore's own where it has none), so the key's
  * bytes never leave the keystore and the sealing is done inside it. Kind Hardware where the key is in secure hardware
  * (StrongBox, or the trusted environment: KeyInfo's security level from API 31, `isInsideSecureHardware` before), Os
  * where the keystore is software's alone. A key is loaded once a process and kept here; the keystore answers slowly
  * after the device wakes, so every call is made on a thread of its own, never the main thread.
  *
  * StrongBox is a secure element with a slow bus: a group's state of 2 MB passes through it whole on every seal and
  * open, which has not yet been timed on a device. */
object SecureKeysBackend {
  private val Prefix = "everyui-sk-"

  // the keys loaded, by alias, and what they say of where they are
  private val keys = new ConcurrentHashMap[String, SecretKey]()
  @volatile private var known: Option[SecureKeyKind] = None

  private val pool = Executors.newCachedThreadPool { (r: Runnable) =>
    val t = new Thread(r, "everyui-secure-keys")
    t.setDaemon(true)
    t
  }

  // `f` on a thread of the pool, as the task is run
  private def off[A](f: => A): Task[A] = Task.defer {
    val done = Task.completable[A]
    pool.execute(() => try done.success(f) catch { case t: Throwable => done.failure(t) })
    done
  }

  private def keystore(): KeyStore = {
    val store = KeyStore.getInstance("AndroidKeyStore")
    store.load(null)
    store
  }

  /** Hardware where a key made or loaded here is in secure hardware, or the device has StrongBox or a hardware
    * keystore; Os otherwise. */
  def kind: SecureKeyKind = known.getOrElse {
    val pm = try Option(everyui.activity.ServiceRuntime.context).map(_.getPackageManager) catch { case _: Throwable => None }
    val hardware = pm.exists { p =>
      (Build.VERSION.SDK_INT >= 28 && p.hasSystemFeature("android.hardware.strongbox_keystore")) ||
        (Build.VERSION.SDK_INT >= 31 && p.hasSystemFeature("android.hardware.hardware_keystore"))
    }
    if (hardware) SecureKeyKind.Hardware else SecureKeyKind.Os
  }

  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] = off {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    // the keystore makes the nonce (it refuses one given it, by default)
    cipher.init(Cipher.ENCRYPT_MODE, key(name, create = true))
    val nonce = cipher.getIV
    if (nonce.length != 12) throw new SecureKeyException("The keystore made a nonce of " + nonce.length + " bytes")
    val out = new Array[Byte](12 + plaintext.length + 16)
    System.arraycopy(nonce, 0, out, 0, 12)
    val n = cipher.doFinal(plaintext, 0, plaintext.length, out, 12)
    if (n != plaintext.length + 16) java.util.Arrays.copyOf(out, 12 + n) else out
  }

  def open(name: String, box: Array[Byte]): Task[Array[Byte]] = off {
    if (box.length < 28)
      throw new SecureKeyException("Not sealed bytes: " + box.length + " bytes is shorter than a nonce and a tag")
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key(name, create = false), new GCMParameterSpec(128, box, 0, 12))
    try cipher.doFinal(box, 12, box.length - 12)
    catch { case _: AEADBadTagException => throw new SecureKeyException("The bytes do not open under the key " + name +
      ": sealed under another key, changed, or cut short") }
  }

  def forget(name: String): Task[Unit] = off {
    val alias = Prefix + name
    keys.synchronized {
      keys.remove(alias)
      val store = keystore()
      if (store.containsAlias(alias)) store.deleteEntry(alias)
    }
  }

  private def key(name: String, create: Boolean): SecretKey = {
    val alias = Prefix + name
    val held = keys.get(alias)
    if (held != null) held
    else keys.synchronized {
      val again = keys.get(alias)
      if (again != null) again
      else {
        val found = Option(keystore().getKey(alias, null)).map(_.asInstanceOf[SecretKey])
        val k = found.getOrElse {
          if (!create) throw new SecureKeyException("There is no key " + name + " (Android keystore): nothing sealed " +
            "under it can be opened")
          made(alias)
        }
        keys.put(alias, k)
        known = Some(where(k))
        k
      }
    }
  }

  private def made(alias: String): SecretKey = {
    def spec(strongBox: Boolean): KeyGenParameterSpec = {
      val b = new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
      if (strongBox && Build.VERSION.SDK_INT >= 28) b.setIsStrongBoxBacked(true)
      b.build()
    }
    def generate(strongBox: Boolean): SecretKey = {
      val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
      g.init(spec(strongBox))
      g.generateKey()
    }
    if (Build.VERSION.SDK_INT >= 28) {
      try generate(strongBox = true)
      catch { case _: StrongBoxUnavailableException => generate(strongBox = false) }
    }
    else generate(strongBox = false)
  }

  // where the keystore says the key is
  private def where(k: SecretKey): SecureKeyKind = try {
    val info = SecretKeyFactory.getInstance(k.getAlgorithm, "AndroidKeyStore").getKeySpec(k, classOf[KeyInfo])
      .asInstanceOf[KeyInfo]
    val secure =
      if (Build.VERSION.SDK_INT >= 31) {
        val level = info.getSecurityLevel
        level == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT || level == KeyProperties.SECURITY_LEVEL_STRONGBOX
      }
      else info.isInsideSecureHardware
    if (secure) SecureKeyKind.Hardware else SecureKeyKind.Os
  } catch { case _: Throwable => SecureKeyKind.Os }
}
