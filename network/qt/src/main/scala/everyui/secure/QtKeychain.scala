package everyui.secure

import everyui.qt.Lib

import scala.scalanative.libc.string.memcpy
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** Keys kept by the macOS Keychain, on Scala Native: a generic password item a name (its service
  * `com.everyui.secure-keys.<app>`, its account the key's name), as the JVM's `MacKeychain` keeps them, through the Qt
  * layer's C++ (everyui_secure.cpp: SecItemCopyMatching, SecItemAdd and SecItemUpdate, SecItemDelete).
  *
  * UNVERIFIED: not yet built or run on a Mac (Voidcraft checks it on a MacBook). */
final class QtKeychain extends SecureKeyHolder {
  private val ItemNotFound = -25300   // errSecItemNotFound

  def kind: SecureKeyKind = SecureKeyKind.Os
  def available: Boolean = Lib.eui_secure_store_kind() == 1

  private def service: String = "com.everyui.secure-keys." + SecureKeys.appName

  def load(name: String): Option[Array[Byte]] = Zone.acquire { implicit z =>
    val length = stackalloc[CSize]()
    val status = stackalloc[CInt]()
    val p = Lib.eui_secure_keychain_read(toCString(service), toCString(name), length, status)
    if (p == null) {
      if (!status == ItemNotFound) None
      else throw new SecureKeyException("The Keychain refused to read the key " + name + " (OSStatus " + !status + ")")
    }
    else {
      val n = (!length).toInt
      val out = new Array[Byte](n)
      if (n > 0) memcpy(out.at(0), p, n.toCSize)
      Lib.eui_free_bytes(p)
      Some(out)
    }
  }

  def save(name: String, key: Array[Byte]): Unit = Zone.acquire { implicit z =>
    val status = Lib.eui_secure_keychain_write(toCString(service), toCString(name),
      toCString("EveryUI key " + name + " (" + SecureKeys.appName + ")"), key.at(0), key.length.toCSize)
    if (status != 0) throw new SecureKeyException("The Keychain refused to keep the key " + name + " (OSStatus " +
      status + ")")
  }

  def delete(name: String): Unit = Zone.acquire { implicit z =>
    val status = Lib.eui_secure_keychain_delete(toCString(service), toCString(name))
    if (status != 0 && status != ItemNotFound)
      throw new SecureKeyException("The Keychain refused to delete the key " + name + " (OSStatus " + status + ")")
  }
}
