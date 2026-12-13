package everyui.secure

import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemoryLayout, MemorySegment, SymbolLookup, ValueLayout}
import java.lang.invoke.MethodHandle
import java.nio.charset.StandardCharsets
import scala.jdk.CollectionConverters.*

/** Keys kept on Windows, on the JVM: the random key protected by DPAPI in the person's own scope (CryptProtectData,
  * which only their account on this machine can undo), with the app's and the key's names as its entropy, and the
  * protected bytes kept in the app's files (`KeyFiles.place()`, `<name>.dpapi`). Through crypt32 over the FFM API.
  *
  * UNVERIFIED: written against the Windows SDK's headers for x64, not yet run on Windows (Voidcraft checks it on a
  * Windows VM). A native image is told of the calls' shapes in META-INF/native-image/com.outr/everyui-secure-keys. */
final class DpapiKeys extends SecureKeyHolder {
  import DpapiKeys.*

  def kind: SecureKeyKind = SecureKeyKind.Os

  def available: Boolean = try CryptProtectData != null catch { case _: Throwable => false }

  private def files: KeyFiles = new KeyFiles(KeyFiles.place(), Suffix)

  def load(name: String): Option[Array[Byte]] = files.read(name).map(p => transform(protect = false, p, entropy(name)))
  def save(name: String, key: Array[Byte]): Unit = files.write(name, transform(protect = true, key, entropy(name)))
  def delete(name: String): Unit = files.delete(name)
}

object DpapiKeys {
  /** A protected key's file's ending. */
  val Suffix: String = ".dpapi"

  private val P = ValueLayout.ADDRESS
  private val I = ValueLayout.JAVA_INT
  private val UiForbidden = 0x1   // CRYPTPROTECT_UI_FORBIDDEN
  // DATA_BLOB: a DWORD's count, then (aligned to 8 on x64) the pointer to the bytes
  private val Blob = MemoryLayout.structLayout(I, MemoryLayout.paddingLayout(4L), P)

  private lazy val linker = Linker.nativeLinker()
  private lazy val crypt32 = SymbolLookup.libraryLookup("crypt32", Arena.global())
  private lazy val kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global())
  private def function(in: SymbolLookup, name: String, d: FunctionDescriptor): MethodHandle =
    linker.downcallHandle(in.find(name).orElseThrow(), d)

  private lazy val CryptProtectData = function(crypt32, "CryptProtectData", FunctionDescriptor.of(I, P, P, P, P, P, I, P))
  private lazy val CryptUnprotectData = function(crypt32, "CryptUnprotectData", FunctionDescriptor.of(I, P, P, P, P, P, I, P))
  private lazy val LocalFree = function(kernel32, "LocalFree", FunctionDescriptor.of(P, P))

  private def call(h: MethodHandle, args: Any*): AnyRef = h.invokeWithArguments(args.map(_.asInstanceOf[AnyRef]).asJava)

  private def entropy(name: String): Array[Byte] =
    ("everyui-secure-keys:" + SecureKeys.appName + ":" + name).getBytes(StandardCharsets.UTF_8)

  private def blob(arena: Arena, bytes: Array[Byte]): MemorySegment = {
    val data = arena.allocate(math.max(1L, bytes.length.toLong))
    MemorySegment.copy(bytes, 0, data, ValueLayout.JAVA_BYTE, 0L, bytes.length)
    val b = arena.allocate(Blob)
    b.set(I, 0L, bytes.length)
    b.set(P, 8L, data)
    b
  }

  private def transform(protect: Boolean, bytes: Array[Byte], entropy: Array[Byte]): Array[Byte] = {
    val arena = Arena.ofConfined()
    try {
      val out = arena.allocate(Blob)
      val ok = call(if (protect) CryptProtectData else CryptUnprotectData, blob(arena, bytes), MemorySegment.NULL,
        blob(arena, entropy), MemorySegment.NULL, MemorySegment.NULL, UiForbidden, out).asInstanceOf[Int]
      if (ok == 0) throw new SecureKeyException("DPAPI refused to " + (if (protect) "protect" else "unprotect") +
        " a key (another account's, or another machine's)")
      val n = out.get(I, 0L)
      val held = out.get(P, 8L).reinterpret(n.toLong)
      val result = held.toArray(ValueLayout.JAVA_BYTE)
      held.fill(0.toByte)
      call(LocalFree, held)
      result
    } finally arena.close()
  }
}
