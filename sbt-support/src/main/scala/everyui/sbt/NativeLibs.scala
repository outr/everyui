package everyui.sbt

import java.io.{File, RandomAccessFile}
import java.nio.{ByteBuffer, ByteOrder}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardCopyOption}
import java.util.zip.{CRC32, ZipEntry, ZipOutputStream}

/** An app's own native libraries in what sbt-everyui packages: on the desktop (NativeLib) copied into a bundle's lib/
  * under the name the JVM gives them, and on Android (AbiLib) at lib/<abi>/ in the APK and the app bundle, stored, not
  * compressed, their data on a 16 KB page of the file, so the system maps them straight from the APK
  * (android:extractNativeLibs="false") on a device of 4 KB pages or of 16 KB (Android 15 and later; Google Play asks
  * it of every app that targets Android 15). What is checked here is checked before anything is packaged, so a library
  * built for the wrong processor, or linked for 4 KB pages only, fails the build rather than the device. */
object NativeLibs {
  /** The page a native library's data starts on in an APK, and the least its segments may be aligned to. */
  val pageSize: Int = 16384

  /** zipalign's extra field that pads a local header so the entry's data starts where it should. */
  private val alignmentField = 0xd935

  /** A fixed time for the entries written here (in the DOS range, so no extended time field is added to the header
    * and its length is the one computed). */
  private val entryTime = 1199145600000L

  private val validName = "[A-Za-z0-9_.+-]+".r

  /** What is wrong with `libs` for a bundle made on `platform`: a name given twice or not a library's, a library with
    * no file for the platform, a file that is not there, or on Linux one built for another processor. */
  def desktopProblems(libs: Seq[NativeLib], platform: NativePlatform): Seq[String] = {
    val twice = libs.groupBy(_.name).collect { case (n, s) if s.size > 1 => s"everyuiNativeLibraries names $n more than once" }
    twice.toSeq.sorted ++ libs.flatMap { l =>
      if (!validName.matches(l.name)) Seq(s"everyuiNativeLibraries: \"${l.name}\" is not a library's name (as " +
        "NativeLibrary.load takes it: voidcraft_mls for libvoidcraft_mls.so)")
      else l.file(platform) match {
        case None => Seq(s"everyuiNativeLibraries: ${l.name} has no file for ${platform.label}, the platform this " +
          s"bundle is made on (it has ${l.files.keys.map(_.label).toSeq.sorted.mkString(", ")})")
        case Some(f) if !f.isFile => Seq(s"everyuiNativeLibraries: ${l.name}'s file for ${platform.label} is not there: $f")
        case Some(f) if platform.os == "linux" =>
          val wanted = (2, if (platform.arch == "aarch64") 183 else 62)
          elfKind(f) match {
            case None => Seq(s"everyuiNativeLibraries: ${l.name}'s file for ${platform.label} is not an ELF library: $f")
            case Some(k) if k != wanted => Seq(s"everyuiNativeLibraries: ${l.name}'s file for ${platform.label} is " +
              s"built for ${describe(k)}: $f")
            case _ => Nil
          }
        // a Mach-O or PE file is not read here: the macOS and Windows libraries are taken as they are (unverified)
        case _ => Nil
      }
    }
  }

  /** `libs`' files for `platform` copied into `dir` (emptied first), each under the name the JVM gives it there: the
    * files, for a bundle's lib/ or java.library.path. */
  def stage(libs: Seq[NativeLib], platform: NativePlatform, dir: File): Seq[File] = {
    Option(dir.listFiles()).toSeq.flatten.foreach(_.delete())
    dir.mkdirs()
    libs.flatMap(l => l.file(platform).map { f =>
      val to = new File(dir, platform.fileName(l.name))
      Files.copy(f.toPath, to.toPath, StandardCopyOption.REPLACE_EXISTING)
      to.setExecutable(true, false)
      to
    })
  }

  /** `libs` checked (desktopProblems) and staged (stage) in `dir` for the machine the build runs on, the platform a Qt
    * bundle and `run` are for: the files, none where there are no libraries, or what is wrong. */
  def staged(libs: Seq[NativeLib], dir: File): Either[String, Seq[File]] =
    if (libs.isEmpty) Right(Nil)
    else NativePlatform.current match {
      case None => Left("everyuiNativeLibraries: this machine (" + sys.props.getOrElse("os.name", "") + " " +
        sys.props.getOrElse("os.arch", "") + ") is none of " + NativePlatform.values.map(_.label).mkString(", "))
      case Some(platform) =>
        val problems = desktopProblems(libs, platform)
        if (problems.nonEmpty) Left(problems.mkString("\n")) else Right(stage(libs, platform, dir))
    }

  /** What is wrong with `libs` for an APK: an ABI Android has not, a file that is not there or is not named
    * lib<name>.so, one built for another ABI's processor, a 64-bit one whose segments are aligned to less than 16 KB,
    * or two at the same place. */
  def androidProblems(libs: Seq[AbiLib]): Seq[String] = {
    val twice = libs.groupBy(_.entry).collect { case (e, s) if s.size > 1 => s"everyuiAndroidJniLibs puts two files at $e" }
    twice.toSeq.sorted ++ libs.flatMap { l =>
      val name = l.file.getName
      AbiLib.abis.get(l.abi) match {
        case None => Seq(s"everyuiAndroidJniLibs: ${l.abi} is not an Android ABI (${AbiLib.abis.keys.toSeq.sorted.mkString(", ")})")
        case Some(_) if !l.file.isFile => Seq(s"everyuiAndroidJniLibs: no file at ${l.file}")
        case Some(_) if !(name.startsWith("lib") && name.endsWith(".so") && name.length > 6) =>
          Seq(s"everyuiAndroidJniLibs: ${l.file} is named $name; System.loadLibrary(\"<name>\") finds lib<name>.so")
        case Some(wanted) => elfKind(l.file) match {
          case None => Seq(s"everyuiAndroidJniLibs: ${l.file} is not an ELF library")
          case Some(k) if k != wanted => Seq(s"everyuiAndroidJniLibs: ${l.file} is built for ${describe(k)}, not ${l.abi}")
          case _ => loadAlignment(l.file).filter(_ < pageSize).toSeq.map { a =>
            s"everyuiAndroidJniLibs: ${l.file}'s segments are aligned to $a bytes, not 16 KB: a device of 16 KB pages " +
              "(Android 15 and later) does not load it, and Google Play refuses it. The NDK links at 16 KB from r28; " +
              "with an older one link with -Wl,-z,max-page-size=16384"
          }
        }
      }
    }
  }

  /** An ELF file's class (1 for 32-bit, 2 for 64-bit) and machine (62 x86-64, 183 aarch64, 40 ARM, 3 x86). */
  def elfKind(file: File): Option[(Int, Int)] = if (!Elf.is(file)) None else {
    val in = new RandomAccessFile(file, "r")
    try {
      val head = new Array[Byte](20)
      in.readFully(head)
      val machine = if (head(5) == 1) (head(18) & 0xff) | ((head(19) & 0xff) << 8)
        else ((head(18) & 0xff) << 8) | (head(19) & 0xff)
      Some((head(4) & 0xff, machine))
    } finally in.close()
  }

  /** The least alignment of a 64-bit little-endian ELF file's loaded segments (PT_LOAD's p_align): what page size it
    * can be mapped on. None for any other file. */
  def loadAlignment(file: File): Option[Long] = elfKind(file).filter(_._1 == 2).flatMap { _ =>
    val in = new RandomAccessFile(file, "r")
    try {
      val head = new Array[Byte](64)
      in.readFully(head)
      val h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
      if (head(5) != 1) None
      else {
        val phoff = h.getLong(0x20)
        val entry = h.getShort(0x36) & 0xffff
        val count = h.getShort(0x38) & 0xffff
        val table = new Array[Byte](entry * count)
        in.seek(phoff)
        in.readFully(table)
        val t = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        (0 until count).map(_ * entry).filter(at => t.getInt(at) == 1).map(at => t.getLong(at + 48)).minOption
      }
    } finally in.close()
  }

  private def describe(kind: (Int, Int)): String =
    AbiLib.abis.collectFirst { case (abi, k) if k == kind => abi }
      .getOrElse(s"ELF class ${kind._1}, machine ${kind._2}")

  /** `bytes` as the stored (not compressed) entry `name` of `out`, its data starting on a 16 KB page of the file: its
    * local header carries zipalign's alignment field, padded to the length that puts the data there. `counting` is
    * the stream `out` writes to, with nothing between them, so its count is where the header starts. */
  def store(out: ZipOutputStream, counting: CountingOutput, name: String, bytes: Array[Byte]): Unit = {
    val crc = new CRC32()
    crc.update(bytes)
    val entry = new ZipEntry(name)
    entry.setMethod(ZipEntry.STORED)
    entry.setSize(bytes.length.toLong)
    entry.setCompressedSize(bytes.length.toLong)
    entry.setCrc(crc.getValue)
    entry.setTime(entryTime)
    // the local header is 30 bytes, the name, then the extra field: the field's least is its 4 bytes of id and length
    // and the 2 of the alignment it asks for
    val headerEnd = counting.written + 30 + name.getBytes(StandardCharsets.UTF_8).length
    val length = 6 + Math.floorMod(-(headerEnd + 6), pageSize.toLong).toInt
    val extra = new Array[Byte](length)
    extra(0) = (alignmentField & 0xff).toByte
    extra(1) = (alignmentField >> 8).toByte
    extra(2) = ((length - 4) & 0xff).toByte
    extra(3) = ((length - 4) >> 8).toByte
    extra(4) = (pageSize & 0xff).toByte
    extra(5) = (pageSize >> 8).toByte
    entry.setExtra(extra)
    out.putNextEntry(entry)
    out.write(bytes)
    out.closeEntry()
  }

  /** Whether a zip entry is a native library of an APK's (lib/<abi>/<file>.so). */
  def isLibrary(name: String): Boolean = name.startsWith("lib/") && name.endsWith(".so") && name.count(_ == '/') == 2

  /** Each native library in the zip at `zip` (an APK): its name, its method (0 stored, 8 deflated) and where its data
    * starts in the file, read from the central directory and each one's local header. */
  def libraries(zip: File): Seq[(String, Int, Long)] = {
    val in = new RandomAccessFile(zip, "r")
    try {
      val length = in.length()
      val tailLength = math.min(length, 65557L).toInt
      val tail = new Array[Byte](tailLength)
      in.seek(length - tailLength)
      in.readFully(tail)
      val t = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
      val end = (tailLength - 22 to 0 by -1).find(i => t.getInt(i) == 0x06054b50)
        .getOrElse(throw new IllegalStateException(s"NativeLibs: $zip is not a zip"))
      val count = t.getShort(end + 10) & 0xffff
      val directory = new Array[Byte]((t.getInt(end + 12) & 0xffffffffL).toInt)
      in.seek(t.getInt(end + 16) & 0xffffffffL)
      in.readFully(directory)
      val d = ByteBuffer.wrap(directory).order(ByteOrder.LITTLE_ENDIAN)
      val found = Seq.newBuilder[(String, Int, Long)]
      var at = 0
      (0 until count).foreach { _ =>
        val method = d.getShort(at + 10) & 0xffff
        val nameLength = d.getShort(at + 28) & 0xffff
        val skip = 46 + nameLength + (d.getShort(at + 30) & 0xffff) + (d.getShort(at + 32) & 0xffff)
        val local = d.getInt(at + 42) & 0xffffffffL
        val name = new String(directory, at + 46, nameLength, StandardCharsets.UTF_8)
        if (isLibrary(name)) {
          val header = new Array[Byte](30)
          in.seek(local)
          in.readFully(header)
          val h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
          found += ((name, method, local + 30 + (h.getShort(26) & 0xffff) + (h.getShort(28) & 0xffff)))
        }
        at += skip
      }
      found.result()
    } finally in.close()
  }

  /** Each native library in `zip` that is compressed, or whose data does not start on a 16 KB page, said. */
  def problems(zip: File): Seq[String] = libraries(zip).flatMap { case (name, method, data) =>
    if (method != ZipEntry.STORED) Seq(s"$name is compressed in ${zip.getName}: a native library is stored, to be mapped from the APK")
    else if (data % pageSize != 0) Seq(s"$name's data starts at $data in ${zip.getName}, not on a 16 KB page")
    else Nil
  }

  /** The app's manifest with android:extractNativeLibs="false" on its application, so the system maps the libraries
    * from the APK rather than copying them out at install; a manifest that says either already is left as it is (with
    * "true" the libraries are copied out, which still loads them). It must have an application. */
  def manifest(text: String): Either[String, String] =
    if (text.contains("android:extractNativeLibs")) Right(text)
    else "<application(?=[\\s>/])".r.findFirstMatchIn(text) match {
      case None => Left("the app's AndroidManifest.xml has no application to say extractNativeLibs on")
      case Some(m) => Right(text.substring(0, m.end) + " android:extractNativeLibs=\"false\"" + text.substring(m.end))
    }

  /** bundletool's configuration for an app bundle with native libraries: the APKs it makes from the bundle (Play's,
    * or build-apks') carry them uncompressed and page-aligned to 16 KB (bundletool's default is 4 KB). bundletool
    * says extractNativeLibs in each APK it makes to match. */
  val bundleConfig: String =
    """{"optimizations":{"uncompressNativeLibraries":{"enabled":true,"alignment":"PAGE_ALIGNMENT_16K"}}}"""

  /** The shrinker's rules for an app with native libraries: every class with a native method keeps its name and
    * those methods' (JNI finds them by name: Java_e2ee_JniMls_call for e2ee.JniMls.call), and each class of `keep`
    * (the ones the library calls back into by name: FindClass, GetMethodID) kept whole. None where there is neither. */
  def rules(jni: Boolean, keep: Seq[String]): Option[String] =
    if (!jni && keep.isEmpty) None
    else Some((
      (if (jni) Seq("# the app's native libraries find their methods by their JNI names",
        "-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }") else Nil) ++
        keep.map(c => s"-keep class $c { *; }")).mkString("", "\n", "\n"))
}
