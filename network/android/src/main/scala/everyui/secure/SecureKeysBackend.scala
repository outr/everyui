package everyui.secure

import android.os.{Build, Looper}
import android.security.keystore.{KeyGenParameterSpec, KeyInfo, KeyProperties, StrongBoxUnavailableException}
import rapid.Task

import java.security.KeyStore
import java.util.concurrent.{Callable, ConcurrentHashMap, Executors, FutureTask, TimeUnit, TimeoutException}
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.{AEADBadTagException, Cipher, KeyGenerator, SecretKey, SecretKeyFactory}

/** Android's keys: an AES-GCM key of 256 bits a name in the Android keystore (alias `everyui-sk-<name>`), made in
  * StrongBox where the device has one (API 28 on, falling back to the keystore's own where it has none), so the key's
  * bytes never leave the keystore and the sealing is done inside it. A key is loaded once a process and kept here; the
  * keystore answers slowly after the device wakes, so every call is made on a thread of its own, never the main thread.
  *
  * `kind` is one answer for the process, from a real key, never from the device's declared features: KeyInfo's
  * security level (`KeystoreLevel`: StrongBox, the trusted environment and "unknown but secure" Hardware, software Os,
  * from API 31; `isInsideSecureHardware` before). The first time it is asked, the probe answers it, on a thread of the
  * pool: the level of a key the app already keeps, or where it keeps none, of a probe key made exactly as a real key is
  * (StrongBox first) under `ProbeAlias` and deleted again. Every key loaded or made after is noted too, and one kept
  * less securely than the answer so far (StrongBox refusing that key) lowers it from then on, logged; nothing raises
  * it. A level that cannot be read is Os, a keystore that can make no key at all Unavailable, the reason logged and kept
  * for `kindProblem`. `kindNow` waits for the probe on the pool; `kind` waits for it too, except on the main thread,
  * where it waits at most `MainWait` and, where the keystore has still not answered (just after the device wakes),
  * answers Os for that call with `kindProblem` saying the answer is not known yet.
  *
  * StrongBox is a secure element with a slow bus: a group's state of 2 MB passes through it whole on every seal and
  * open, which has not yet been timed on a device. */
object SecureKeysBackend {
  private val Prefix = "everyui-sk-"
  /** The probe key's alias: a key's name never starts with '.' (`SecureKeys.valid`), so no key of the app's is it. */
  val ProbeAlias: String = Prefix + ".probe"
  // how long `kind` waits for the probe on the main thread: well inside the five seconds before Android calls the app
  // not responding
  private val MainWait = 2000L
  private val NotYet = "not known yet: the Android keystore has not answered the probe (SecureKeys.kindNow waits for it)"

  // the keys loaded, by alias
  private val keys = new ConcurrentHashMap[String, SecretKey]()
  // the kind kept for the process, and why it is no better where something stopped it
  @volatile private var known: Option[SecureKeyKind] = None
  @volatile private var problem: Option[String] = None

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

  // the probe, started the first time the kind is asked before a key has answered it
  // (a FutureTask, not a CompletableFuture, which Android has only from API 24)
  private lazy val probe: FutureTask[SecureKeyKind] = {
    val answer = new FutureTask[SecureKeyKind](new Callable[SecureKeyKind] {
      def call(): SecureKeyKind = try probed() catch { case t: Throwable => unavailable("the probe failed: " + why(t)) }
    })
    pool.execute(answer)
    answer
  }

  /** Where keys are kept, from a real key: see the object's note. */
  def kind: SecureKeyKind = known.getOrElse {
    val main = Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()
    try {
      if (main) probe.get(MainWait, TimeUnit.MILLISECONDS) else probe.get()
    } catch {
      // the main thread is not kept waiting on a slow keystore: Os for this call, and kindProblem says so
      case _: TimeoutException => SecureKeyKind.Os
      case _: Exception => known.getOrElse(SecureKeyKind.Os)
    }
  }

  def kindNow: Task[SecureKeyKind] = off(kind)

  def kindProblem: Option[String] = {
    kind
    if (known.isEmpty) Some(NotYet) else problem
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
        noted(k)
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

  // the kind from a real key: one the app keeps, else a probe key made as one is and deleted again
  private def probed(): SecureKeyKind =
    (try Right(keystore()) catch { case t: Throwable => Left(t) }) match {
      case Left(t) => unavailable("the Android keystore could not be opened: " + why(t))
      case Right(store) =>
        kept(store) match {
          case Some(k) => noted(k)
          case None =>
            (try Right(made(ProbeAlias)) catch { case t: Throwable => Left(t) }) match {
              case Left(t) => unavailable("the Android keystore could make no key: " + why(t))
              case Right(k) =>
                try noted(k)
                finally {
                  try store.deleteEntry(ProbeAlias)
                  catch { case t: Throwable => everyui.scribe.warn("SecureKeys: the probe key was not deleted: " + why(t)) }
                }
            }
        }
    }

  // a key the app keeps already, where it keeps one it can load
  private def kept(store: KeyStore): Option[SecretKey] = {
    import scala.jdk.CollectionConverters.*
    try store.aliases().asScala.filter(a => a.startsWith(Prefix) && a != ProbeAlias).flatMap { a =>
      try Option(store.getKey(a, null)).collect { case k: SecretKey => k } catch { case _: Throwable => None }
    }.nextOption()
    catch { case _: Throwable => None }
  }

  // the kind where the keystore can make no key; a real key's level, should one have been noted since, stands
  private def unavailable(reason: String): SecureKeyKind = synchronized {
    everyui.scribe.warn("SecureKeys: kind Unavailable: " + reason)
    if (known.isEmpty) {
      known = Some(SecureKeyKind.Unavailable)
      problem = Some(reason)
    }
    known.get
  }

  // `k`'s level noted: the kind from now on
  private def noted(k: SecretKey): SecureKeyKind = {
    val (level, unsure) = try levelOf(k)
      catch { case t: Throwable => (SecureKeyKind.Os, Some("the keystore did not say where its key is kept: " + why(t))) }
    unsure.foreach(u => everyui.scribe.warn("SecureKeys: kind Os: " + u))
    synchronized {
      val before = known
      val now = KeystoreLevel.next(before, level)
      if (!before.contains(now)) {
        before.filter(_ != SecureKeyKind.Unavailable).foreach { b =>
          everyui.scribe.warn("SecureKeys: a key was kept at " + level + ", below the " + b + " of the keys before it " +
            "(StrongBox refused it?): kind is " + now + " from now on")
        }
        known = Some(now)
        problem = unsure
      }
      else if (level == now && problem.isEmpty) problem = unsure
      now
    }
  }

  // what KeyInfo says of where `k` is kept
  private def levelOf(k: SecretKey): (SecureKeyKind, Option[String]) = {
    val info = SecretKeyFactory.getInstance(k.getAlgorithm, "AndroidKeyStore").getKeySpec(k, classOf[KeyInfo])
      .asInstanceOf[KeyInfo]
    if (Build.VERSION.SDK_INT >= 31) KeystoreLevel.kind(info.getSecurityLevel)
    else (KeystoreLevel.kindBefore31(info.isInsideSecureHardware), None)
  }

  private def why(t: Throwable): String =
    t.getClass.getSimpleName + Option(t.getMessage).fold("")(m => ": " + m)
}
