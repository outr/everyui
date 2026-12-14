package everyui.secure

import everyui.qt.Lib

import java.nio.charset.StandardCharsets
import scala.scalanative.libc.string.memcpy
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** Keys kept on Windows, on Scala Native: the random key protected by DPAPI in the person's own scope, with the app's
  * and the key's names as its entropy, kept in the app's files (`KeyFiles.place()`, `<name>.dpapi`), as the JVM's
  * `DpapiKeys` keeps them (the same files), through the Qt layer's C++ (everyui_secure.cpp: CryptProtectData,
  * CryptUnprotectData).
  *
  * UNVERIFIED: not yet built or run on Windows (Voidcraft checks it on a Windows VM). */
final class QtDpapiKeys extends SecureKeyHolder {
  def kind: SecureKeyKind = SecureKeyKind.Os
  def available: Boolean = Lib.eui_secure_store_kind() == 2

  private def files: KeyFiles = new KeyFiles(KeyFiles.place(), ".dpapi")

  def load(name: String): Option[Array[Byte]] = files.read(name).map(p => transform(protect = false, p, name))
  def save(name: String, key: Array[Byte]): Unit = files.write(name, transform(protect = true, key, name))
  def delete(name: String): Unit = files.delete(name)

  private def transform(protect: Boolean, bytes: Array[Byte], name: String): Array[Byte] = {
    val entropy = ("everyui-secure-keys:" + SecureKeys.appName + ":" + name).getBytes(StandardCharsets.UTF_8)
    val input = if (bytes.isEmpty) new Array[Byte](1) else bytes
    val length = stackalloc[CSize]()
    val error = stackalloc[CInt]()
    val p = Lib.eui_secure_dpapi(input.at(0), bytes.length.toCSize, entropy.at(0), entropy.length.toCSize,
      if (protect) 1 else 0, length, error)
    if (p == null) {
      val code = !error
      throw DpapiFailure.failure(protect, code, text(code))
    }
    val n = (!length).toInt
    val out = new Array[Byte](n)
    if (n > 0) memcpy(out.at(0), p, n.toCSize)
    Lib.eui_free_bytes(p)
    out
  }

  // the system's text for a Windows error ("" where it has none)
  private def text(code: Int): String = {
    val p = Lib.eui_secure_error_text(code)
    if (p == null) ""
    else {
      val s = fromCString(p)
      Lib.eui_free_str(p)
      s.trim
    }
  }
}
