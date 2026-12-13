package everyui.secure

import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemorySegment, SymbolLookup, ValueLayout}
import java.lang.invoke.MethodHandle
import scala.jdk.CollectionConverters.*

/** Keys kept by the macOS Keychain, on the JVM: a generic password item a name (its service
  * `com.everyui.secure-keys.<app>`, its account the key's name) holding the random key, through Security.framework's
  * SecItem calls over the FFM API (JDK 22's), no library of EveryUI's own.
  *
  * UNVERIFIED: written against Apple's headers, not yet run on a Mac (Voidcraft checks it on a MacBook). Items go to
  * the login keychain (no kSecUseDataProtectionKeychain, which an unsigned app cannot use), so the system may ask the
  * person to let a changed build read what an earlier one kept. A native image is told of the calls' shapes in
  * META-INF/native-image/com.outr/everyui-secure-keys. */
final class MacKeychain extends SecureKeyHolder {
  import MacKeychain.*

  def kind: SecureKeyKind = SecureKeyKind.Os

  def available: Boolean = try SecItemCopyMatching != null && kSecClass != null catch { case _: Throwable => false }

  def load(name: String): Option[Array[Byte]] = MacKeychain.synchronized {
    val arena = Arena.ofConfined()
    try {
      val service = text(arena, serviceName)
      val account = text(arena, name)
      val query = dictionary(arena, Seq(kSecClass -> kSecClassGenericPassword, kSecAttrService -> service,
        kSecAttrAccount -> account, kSecReturnData -> kCFBooleanTrue, kSecMatchLimit -> kSecMatchLimitOne))
      val result = arena.allocate(P)
      result.set(P, 0L, MemorySegment.NULL)
      val status = call(SecItemCopyMatching, query, result).asInstanceOf[Int]
      release(query, service, account)
      if (status == ItemNotFound) None
      else if (status != 0) throw new SecureKeyException("The Keychain refused to read the key " + name + " (OSStatus " +
        status + ")")
      else {
        val data = result.get(P, 0L)
        val n = call(CFDataGetLength, data).asInstanceOf[Long]
        val bytes = call(CFDataGetBytePtr, data).asInstanceOf[MemorySegment].reinterpret(n).toArray(ValueLayout.JAVA_BYTE)
        release(data)
        Some(bytes)
      }
    } finally arena.close()
  }

  def save(name: String, key: Array[Byte]): Unit = MacKeychain.synchronized {
    val arena = Arena.ofConfined()
    try {
      val service = text(arena, serviceName)
      val account = text(arena, name)
      val label = text(arena, "EveryUI key " + name + " (" + SecureKeys.appName + ")")
      val bytes = arena.allocate(math.max(1L, key.length.toLong))
      MemorySegment.copy(key, 0, bytes, ValueLayout.JAVA_BYTE, 0L, key.length)
      val data = call(CFDataCreate, MemorySegment.NULL, bytes, key.length.toLong).asInstanceOf[MemorySegment]
      val query = dictionary(arena, Seq(kSecClass -> kSecClassGenericPassword, kSecAttrService -> service,
        kSecAttrAccount -> account))
      val change = dictionary(arena, Seq(kSecValueData -> data))
      var status = call(SecItemUpdate, query, change).asInstanceOf[Int]
      if (status == ItemNotFound) {
        val item = dictionary(arena, Seq(kSecClass -> kSecClassGenericPassword, kSecAttrService -> service,
          kSecAttrAccount -> account, kSecAttrLabel -> label, kSecValueData -> data))
        status = call(SecItemAdd, item, MemorySegment.NULL).asInstanceOf[Int]
        release(item)
      }
      release(query, change, data, service, account, label)
      if (status != 0) throw new SecureKeyException("The Keychain refused to keep the key " + name + " (OSStatus " +
        status + ")")
    } finally arena.close()
  }

  def delete(name: String): Unit = MacKeychain.synchronized {
    val arena = Arena.ofConfined()
    try {
      val service = text(arena, serviceName)
      val account = text(arena, name)
      val query = dictionary(arena, Seq(kSecClass -> kSecClassGenericPassword, kSecAttrService -> service,
        kSecAttrAccount -> account))
      val status = call(SecItemDelete, query).asInstanceOf[Int]
      release(query, service, account)
      if (status != 0 && status != ItemNotFound)
        throw new SecureKeyException("The Keychain refused to delete the key " + name + " (OSStatus " + status + ")")
    } finally arena.close()
  }

  private def serviceName: String = "com.everyui.secure-keys." + SecureKeys.appName
}

object MacKeychain {
  private val P = ValueLayout.ADDRESS
  private val J = ValueLayout.JAVA_LONG
  private val I = ValueLayout.JAVA_INT
  private val ItemNotFound = -25300   // errSecItemNotFound
  private val Utf8 = 0x08000100       // kCFStringEncodingUTF8

  private lazy val linker = Linker.nativeLinker()
  private lazy val security =
    SymbolLookup.libraryLookup("/System/Library/Frameworks/Security.framework/Security", Arena.global())
  private lazy val foundation =
    SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", Arena.global())

  private def function(in: SymbolLookup, name: String, d: FunctionDescriptor): MethodHandle =
    linker.downcallHandle(in.find(name).orElseThrow(), d)
  // a framework's global that holds a CFTypeRef (kSecClass, kCFBooleanTrue): the reference it holds
  private def global(in: SymbolLookup, name: String): MemorySegment =
    in.find(name).orElseThrow().reinterpret(8L).get(P, 0L)

  private lazy val CFStringCreateWithCString = function(foundation, "CFStringCreateWithCString", FunctionDescriptor.of(P, P, P, I))
  private lazy val CFDataCreate = function(foundation, "CFDataCreate", FunctionDescriptor.of(P, P, P, J))
  private lazy val CFDataGetLength = function(foundation, "CFDataGetLength", FunctionDescriptor.of(J, P))
  private lazy val CFDataGetBytePtr = function(foundation, "CFDataGetBytePtr", FunctionDescriptor.of(P, P))
  private lazy val CFDictionaryCreate = function(foundation, "CFDictionaryCreate", FunctionDescriptor.of(P, P, P, P, J, P, P))
  private lazy val CFRelease = function(foundation, "CFRelease", FunctionDescriptor.ofVoid(P))
  private lazy val SecItemCopyMatching = function(security, "SecItemCopyMatching", FunctionDescriptor.of(I, P, P))
  private lazy val SecItemAdd = function(security, "SecItemAdd", FunctionDescriptor.of(I, P, P))
  private lazy val SecItemUpdate = function(security, "SecItemUpdate", FunctionDescriptor.of(I, P, P))
  private lazy val SecItemDelete = function(security, "SecItemDelete", FunctionDescriptor.of(I, P))

  private lazy val kSecClass = global(security, "kSecClass")
  private lazy val kSecClassGenericPassword = global(security, "kSecClassGenericPassword")
  private lazy val kSecAttrService = global(security, "kSecAttrService")
  private lazy val kSecAttrAccount = global(security, "kSecAttrAccount")
  private lazy val kSecAttrLabel = global(security, "kSecAttrLabel")
  private lazy val kSecValueData = global(security, "kSecValueData")
  private lazy val kSecReturnData = global(security, "kSecReturnData")
  private lazy val kSecMatchLimit = global(security, "kSecMatchLimit")
  private lazy val kSecMatchLimitOne = global(security, "kSecMatchLimitOne")
  private lazy val kCFBooleanTrue = global(foundation, "kCFBooleanTrue")
  // the callbacks' structs themselves, by their place
  private lazy val keyCallBacks = foundation.find("kCFTypeDictionaryKeyCallBacks").orElseThrow()
  private lazy val valueCallBacks = foundation.find("kCFTypeDictionaryValueCallBacks").orElseThrow()

  private def call(h: MethodHandle, args: Any*): AnyRef = h.invokeWithArguments(args.map(_.asInstanceOf[AnyRef]).asJava)

  private def text(arena: Arena, s: String): MemorySegment =
    call(CFStringCreateWithCString, MemorySegment.NULL, arena.allocateFrom(s), Utf8).asInstanceOf[MemorySegment]

  private def dictionary(arena: Arena, pairs: Seq[(MemorySegment, MemorySegment)]): MemorySegment = {
    val keys = arena.allocate(P, pairs.length.toLong)
    val values = arena.allocate(P, pairs.length.toLong)
    var i = 0
    while (i < pairs.length) {
      keys.setAtIndex(P, i.toLong, pairs(i)._1)
      values.setAtIndex(P, i.toLong, pairs(i)._2)
      i += 1
    }
    call(CFDictionaryCreate, MemorySegment.NULL, keys, values, pairs.length.toLong, keyCallBacks, valueCallBacks)
      .asInstanceOf[MemorySegment]
  }

  private def release(refs: MemorySegment*): Unit =
    refs.foreach(r => if (r.address != 0L) call(CFRelease, r))
}
