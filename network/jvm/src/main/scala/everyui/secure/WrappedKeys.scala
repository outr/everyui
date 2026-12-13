package everyui.secure

import java.util.concurrent.ConcurrentHashMap

/** A desktop's `SecureKeys` (the JavaFX desktop's and Qt's, the JVM's and Scala Native's): a random 256-bit key per
  * name, kept by the system's store (`system`: the Secret Service, the Keychain, DPAPI), or by a spec's
  * (`SecureKeys.holder`), or, where neither is reachable and the app allows it, plainly in its files (`PlainKeys`); and
  * AES-GCM done here with it (`encrypt`, the nonce given, answering the nonce, ciphertext and tag; `decrypt`, the same
  * back to the plaintext, throwing where the tag does not match), the platform's own (javax.crypto) or EveryUI's
  * (`AesGcm`, on Scala Native).
  *
  * A key is asked of its store once a process and kept here after, as long as the store it came from is the one in use;
  * two calls making a name's first key at once make one. Every call may wait on its store (a keyring unlocked by a
  * prompt), so it is made inside the task, off the thread that draws. */
final class WrappedKeys(system: () => Option[SecureKeyHolder],
                        encrypt: (Array[Byte], Array[Byte], Array[Byte]) => Array[Byte],
                        decrypt: (Array[Byte], Array[Byte]) => Array[Byte],
                        nowhere: String) {
  private val random = new java.security.SecureRandom()
  // each name's key, with the store it came from
  private val keys = new ConcurrentHashMap[String, (SecureKeyHolder, Array[Byte])]()
  private val locks = new ConcurrentHashMap[String, AnyRef]()
  // the plain store, made again as its directory changes
  @volatile private var plain: Option[PlainKeys] = None

  private def plainHere(): PlainKeys = synchronized {
    val dir = KeyFiles.place()
    plain.filter(_.directory == dir).getOrElse {
      val made = new PlainKeys(new KeyFiles(dir, PlainKeys.Suffix))
      plain = Some(made)
      made
    }
  }

  // the system's store, or a spec's
  private def store(): Option[SecureKeyHolder] = SecureKeys.holder.orElse(system())

  /** The store keys are kept in now: the system's where it answers, else the plain files where they are allowed. */
  def holder(): Option[SecureKeyHolder] = {
    val own = store().filter(h => try h.available catch { case _: Throwable => false })
    if (own.nonEmpty) own else if (SecureKeys.allowPlain) Some(plainHere()) else None
  }

  def kind: SecureKeyKind = holder().fold(SecureKeyKind.Unavailable)(_.kind)

  def seal(name: String, plaintext: Array[Byte]): Array[Byte] = {
    val nonce = new Array[Byte](12)
    random.nextBytes(nonce)
    encrypt(key(name, create = true), nonce, plaintext)
  }

  def open(name: String, box: Array[Byte]): Array[Byte] = {
    if (box.length < 28)
      throw new SecureKeyException("Not sealed bytes: " + box.length + " bytes is shorter than a nonce and a tag")
    val k = key(name, create = false)
    try decrypt(k, box)
    catch {
      case e: SecureKeyException => throw e
      case _: Throwable => throw new SecureKeyException("The bytes do not open under the key " + name +
        ": sealed under another key, changed, or cut short")
    }
  }

  def forget(name: String): Unit = lock(name).synchronized {
    keys.remove(name)
    // a key kept plainly before is deleted too, whether or not plain keys are allowed now
    plainHere().delete(name)
    val own = store().filter(h => try h.available catch { case _: Throwable => false })
    own.foreach(_.delete(name))
    if (own.isEmpty && !SecureKeys.allowPlain) throw SecureKeys.refused(nowhere)
  }

  private def lock(name: String): AnyRef = {
    val made = new AnyRef
    val held = locks.putIfAbsent(name, made)
    if (held == null) made else held
  }

  private def key(name: String, create: Boolean): Array[Byte] = {
    val h = holder().getOrElse(throw SecureKeys.refused(nowhere))
    val cached = keys.get(name)
    if (cached != null && (cached._1 eq h)) cached._2
    else lock(name).synchronized {
      val again = keys.get(name)
      if (again != null && (again._1 eq h)) again._2
      else {
        val raw = h.load(name) match {
          case Some(k) => k
          case None if create =>
            val k = new Array[Byte](32)
            random.nextBytes(k)
            h.save(name, k)
            // what the store holds now, should another process have made the name's key at the same moment
            h.load(name).getOrElse(k)
          case None => throw new SecureKeyException("There is no key " + name + " (" + h.kind + "): nothing sealed " +
            "under it can be opened")
        }
        if (raw.length != 32) throw new SecureKeyException("The key kept for " + name + " is not a 256-bit key")
        keys.put(name, (h, raw))
        raw
      }
    }
  }
}
