package everyui.sbt

import java.io.{File, FileOutputStream, RandomAccessFile}
import java.nio.{ByteBuffer, ByteOrder}
import java.nio.file.{Files, Path}
import java.util.zip.{CRC32, ZipEntry, ZipFile, ZipOutputStream}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An app's own native libraries as sbt-everyui packages them (NativeLibs): in an APK at lib/<abi>/, stored and their
  * data on a 16 KB page, which the check after signing reads back from the zip's own headers; each checked for its
  * ABI's processor and 16 KB segments first; the manifest's extractNativeLibs, bundletool's configuration and the
  * shrinker's rules; and on the desktop each platform's file under the name the JVM gives it, in a bundle's lib/ that
  * its launcher puts on java.library.path. */
class NativeLibsSpec extends AnyWordSpec with Matchers {
  private val work = Files.createDirectories(new File("target/native-libs-spec").getAbsoluteFile.toPath)
  private def fresh(label: String): Path = Files.createDirectories(work.resolve(s"$label-${System.nanoTime()}"))

  /** A 64-bit little-endian ELF shared library's headers (`machine`, one loaded segment aligned to `align`), or a
    * 32-bit one's (no segments read), padded to `size` bytes. */
  private def elf(dir: Path, name: String, machine: Int, align: Long = 16384, bits: Int = 64, size: Int = 4096): File = {
    val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    b.put(0, 0x7f.toByte).put(1, 'E'.toByte).put(2, 'L'.toByte).put(3, 'F'.toByte)
    b.put(4, (if (bits == 64) 2 else 1).toByte).put(5, 1.toByte).put(6, 1.toByte)
    b.putShort(16, 3.toShort).putShort(18, machine.toShort)
    if (bits == 64) {
      b.putLong(0x20, 64L).putShort(0x36, 56.toShort).putShort(0x38, 1.toShort)
      b.putInt(64, 1).putLong(64 + 48, align)
    }
    val f = dir.resolve(name).toFile
    Files.write(f.toPath, b.array())
    f
  }

  /** A zip of `entries` (deflated unless stored by NativeLibs.store, the way AndroidApk writes the APK's libraries). */
  private def apk(file: File, entries: Seq[(String, Array[Byte])], libraries: Seq[(String, Array[Byte])]): File = {
    val counting = new CountingOutput(new java.io.BufferedOutputStream(new FileOutputStream(file)))
    val out = new ZipOutputStream(counting)
    try {
      entries.foreach { case (name, bytes) =>
        out.putNextEntry(new ZipEntry(name))
        out.write(bytes)
        out.closeEntry()
      }
      libraries.foreach { case (name, bytes) => NativeLibs.store(out, counting, name, bytes) }
    } finally out.close()
    file
  }

  private def bytes(n: Int, seed: Int): Array[Byte] = Array.tabulate(n)(i => ((i * 31 + seed) & 0xff).toByte)

  "An APK's native libraries" should {
    "be stored at lib/<abi>/, each one's data starting on a 16 KB page, which the check reads back" in {
      val dir = fresh("aligned")
      val arm = bytes(70001, 1)
      val x86 = bytes(12345, 2)
      // what comes before them in an APK: the manifest, resources and dex, of lengths that leave no page boundary
      val file = apk(dir.resolve("app.apk").toFile,
        Seq("AndroidManifest.xml" -> bytes(1777, 3), "classes.dex" -> bytes(40003, 4), "res/a.xml" -> bytes(9, 5)),
        Seq("lib/arm64-v8a/libvoidcraft_mls.so" -> arm, "lib/x86_64/libvoidcraft_mls.so" -> x86))
      val found = NativeLibs.libraries(file)
      found.map(_._1) shouldBe Seq("lib/arm64-v8a/libvoidcraft_mls.so", "lib/x86_64/libvoidcraft_mls.so")
      found.foreach { case (_, method, data) =>
        method shouldBe ZipEntry.STORED
        data % 16384 shouldBe 0L
      }
      NativeLibs.problems(file) shouldBe empty
      // the zip is a zip as any reader has it, each library whole, and its data where the check said, as it is
      val zip = new ZipFile(file)
      try {
        Seq("lib/arm64-v8a/libvoidcraft_mls.so" -> arm, "lib/x86_64/libvoidcraft_mls.so" -> x86).foreach { case (name, content) =>
          val e = zip.getEntry(name)
          e.getMethod shouldBe ZipEntry.STORED
          zip.getInputStream(e).readAllBytes() shouldBe content
        }
      } finally zip.close()
      val in = new RandomAccessFile(file, "r")
      try found.zip(Seq(arm, x86)).foreach { case ((_, _, data), content) =>
        val read = new Array[Byte](content.length)
        in.seek(data)
        in.readFully(read)
        read shouldBe content
      } finally in.close()
    }

    "be found wanting where one is compressed or off its page" in {
      val dir = fresh("misaligned")
      val file = dir.resolve("bad.apk").toFile
      val out = new ZipOutputStream(new FileOutputStream(file))
      try {
        out.putNextEntry(new ZipEntry("lib/arm64-v8a/libdeflated.so"))
        out.write(bytes(5000, 6))
        out.closeEntry()
        val content = bytes(3000, 7)
        val crc = new CRC32()
        crc.update(content)
        val stored = new ZipEntry("lib/x86_64/libstored.so")
        stored.setMethod(ZipEntry.STORED)
        stored.setSize(content.length.toLong)
        stored.setCompressedSize(content.length.toLong)
        stored.setCrc(crc.getValue)
        out.putNextEntry(stored)
        out.write(content)
        out.closeEntry()
        out.putNextEntry(new ZipEntry("assets/libnot-a-library.so"))
        out.write(bytes(10, 8))
        out.closeEntry()
      } finally out.close()
      val problems = NativeLibs.problems(file)
      problems should have size 2
      problems.exists(p => p.contains("libdeflated.so") && p.contains("compressed")) shouldBe true
      problems.exists(p => p.contains("libstored.so") && p.contains("16 KB")) shouldBe true
    }

    "be checked for their ABI's processor, their name and 16 KB segments before anything is packaged" in {
      val dir = fresh("abis")
      val good = Seq(AbiLib("arm64-v8a", elf(dir, "libvoidcraft_mls.so", 183)),
        AbiLib("x86_64", elf(Files.createDirectories(dir.resolve("x86_64")), "libvoidcraft_mls.so", 62)),
        AbiLib("armeabi-v7a", elf(Files.createDirectories(dir.resolve("arm")), "libvoidcraft_mls.so", 40, bits = 32)))
      NativeLibs.androidProblems(good) shouldBe empty
      good.head.entry shouldBe "lib/arm64-v8a/libvoidcraft_mls.so"

      def one(l: AbiLib): String = {
        val p = NativeLibs.androidProblems(Seq(l))
        p should have size 1
        p.head
      }
      one(AbiLib("mips", good.head.file)) should include("not an Android ABI")
      one(AbiLib("arm64-v8a", dir.resolve("libmissing.so").toFile)) should include("no file")
      one(AbiLib("arm64-v8a", elf(dir, "voidcraft_mls.so", 183))) should include("lib<name>.so")
      // the desktop's x86-64 build put in the phone's directory
      one(AbiLib("arm64-v8a", elf(Files.createDirectories(dir.resolve("wrong")), "libvoidcraft_mls.so", 62))) should
        include("built for x86_64, not arm64-v8a")
      one(AbiLib("arm64-v8a", elf(Files.createDirectories(dir.resolve("4k")), "libvoidcraft_mls.so", 183, align = 4096))) should
        include("aligned to 4096 bytes, not 16 KB")
      val notElf = dir.resolve("libtext.so").toFile
      Files.write(notElf.toPath, bytes(200, 9))
      one(AbiLib("x86_64", notElf)) should include("not an ELF library")
      NativeLibs.androidProblems(Seq(good.head, good.head)).head should include("two files at lib/arm64-v8a/libvoidcraft_mls.so")
    }

    "have the manifest say extractNativeLibs false, unless it says so itself" in {
      val manifest =
        """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example">
          |  <application android:label="Example">
          |  </application>
          |</manifest>
          |""".stripMargin
      NativeLibs.manifest(manifest) shouldBe Right(manifest.replace("<application android:label",
        "<application android:extractNativeLibs=\"false\" android:label"))
      NativeLibs.manifest("<manifest><application>\n</application></manifest>") shouldBe
        Right("<manifest><application android:extractNativeLibs=\"false\">\n</application></manifest>")
      val own = manifest.replace("<application ", "<application android:extractNativeLibs=\"true\" ")
      NativeLibs.manifest(own) shouldBe Right(own)
      NativeLibs.manifest("<manifest><applications/></manifest>").isLeft shouldBe true
    }

    "have bundletool make its APKs with them uncompressed on 16 KB pages" in {
      NativeLibs.bundleConfig should include("\"uncompressNativeLibraries\":{\"enabled\":true,\"alignment\":\"PAGE_ALIGNMENT_16K\"}")
    }

    "keep their classes' JNI names and the classes named, and add no rules without either" in {
      NativeLibs.rules(jni = false, Nil) shouldBe None
      val rules = NativeLibs.rules(jni = true, Seq("e2ee.JniMls")).get
      rules should include("-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }")
      rules should include("-keep class e2ee.JniMls { *; }")
      NativeLibs.rules(jni = false, Seq("e2ee.Callback")).get should not include "native <methods>"
    }
  }

  "A desktop's native libraries" should {
    "be named in a bundle's lib/ as the JVM finds them on each platform" in {
      val dir = fresh("desktop")
      val linux = elf(dir, "build-linux.so", 62)
      val mac = dir.resolve("build-mac.dylib").toFile
      Files.write(mac.toPath, bytes(100, 10))
      val win = dir.resolve("build-win.dll").toFile
      Files.write(win.toPath, bytes(100, 11))
      val lib = NativeLib("voidcraft_mls", Map(NativePlatform.LinuxX64 -> linux, NativePlatform.MacArm64 -> mac,
        NativePlatform.WindowsX64 -> win))
      NativeLibs.stage(Seq(lib), NativePlatform.LinuxX64, dir.resolve("linux-lib").toFile).map(_.getName) shouldBe
        Seq("libvoidcraft_mls.so")
      NativeLibs.stage(Seq(lib), NativePlatform.MacArm64, dir.resolve("mac-lib").toFile).map(_.getName) shouldBe
        Seq("libvoidcraft_mls.dylib")
      NativeLibs.stage(Seq(lib), NativePlatform.WindowsX64, dir.resolve("win-lib").toFile).map(_.getName) shouldBe
        Seq("voidcraft_mls.dll")
      Files.readAllBytes(dir.resolve("linux-lib").resolve("libvoidcraft_mls.so")) shouldBe Files.readAllBytes(linux.toPath)
      Seq(NativePlatform.LinuxX64, NativePlatform.MacArm64, NativePlatform.WindowsX64)
        .foreach(p => NativeLibs.desktopProblems(Seq(lib), p) shouldBe empty)
    }

    "be checked for the platform the bundle is made on" in {
      val dir = fresh("desktop-problems")
      val arm = elf(dir, "libarm.so", 183)
      NativeLibs.desktopProblems(Seq(NativeLib("mls", Map(NativePlatform.LinuxX64 -> arm))), NativePlatform.LinuxX64)
        .head should include("built for arm64-v8a")
      NativeLibs.desktopProblems(Seq(NativeLib("mls", Map(NativePlatform.LinuxArm64 -> arm))), NativePlatform.LinuxArm64) shouldBe empty
      NativeLibs.desktopProblems(Seq(NativeLib("mls", Map(NativePlatform.MacArm64 -> arm))), NativePlatform.LinuxX64)
        .head should include("no file for linux-x86_64")
      NativeLibs.desktopProblems(Seq(NativeLib("lib/mls", Map(NativePlatform.LinuxX64 -> arm))), NativePlatform.LinuxX64)
        .head should include("not a library's name")
      NativeLibs.desktopProblems(Seq(NativeLib("mls", Map(NativePlatform.LinuxX64 -> dir.resolve("gone.so").toFile))),
        NativePlatform.LinuxX64).head should include("not there")
      val twice = NativeLib("mls", Map(NativePlatform.LinuxArm64 -> arm))
      NativeLibs.desktopProblems(Seq(twice, twice), NativePlatform.LinuxArm64).head should include("more than once")
    }

    "know the platform from the JVM's names for it" in {
      NativePlatform.of("Linux", "amd64") shouldBe Some(NativePlatform.LinuxX64)
      NativePlatform.of("Linux", "aarch64") shouldBe Some(NativePlatform.LinuxArm64)
      NativePlatform.of("Mac OS X", "aarch64") shouldBe Some(NativePlatform.MacArm64)
      NativePlatform.of("Mac OS X", "x86_64") shouldBe Some(NativePlatform.MacX64)
      NativePlatform.of("Windows 11", "amd64") shouldBe Some(NativePlatform.WindowsX64)
      NativePlatform.of("FreeBSD", "amd64") shouldBe None
    }

    "be on the JVM launcher's java.library.path, before what the JVM has without it, only where there are any" in {
      val jvm = Some(QtBundleJvm(Nil, Nil, "com.example.Main", Nil))
      val launcher = QtBundle.script("example", "6.10.1", native = false, jvm, appLibraries = true)
      launcher should include("\"-Djava.library.path=$here/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}:/usr/java/packages/lib:")
      launcher should include("--enable-native-access=ALL-UNNAMED")
      QtBundle.script("example", "6.10.1", native = false, jvm) should not include "java.library.path"
      QtBundle.script("example", "6.10.1", native = true, None, appLibraries = true) should not include "java.library.path"
    }
  }
}
