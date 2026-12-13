package everyui.nativelib

import java.lang.foreign.SymbolLookup
import java.nio.file.{Files, Path, Paths, StandardCopyOption}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An app's own native library found and loaded on the desktop's JVM (NativeLibrary): from the directories a bundle
  * puts on java.library.path, under the name the JVM gives it, by System.load for JNI and as a SymbolLookup for FFM,
  * once each; and why not where it is not there. Nothing can be built for it here, so the library is the system's
  * zlib, copied in under a name of its own (Linux, where this machine has it). */
class NativeLibrarySpec extends AnyWordSpec with Matchers {
  private val zlib: Option[Path] = Seq("/usr/lib/libz.so.1", "/usr/lib64/libz.so.1", "/lib/x86_64-linux-gnu/libz.so.1",
    "/lib/aarch64-linux-gnu/libz.so.1").map(Paths.get(_)).find(p => Files.isRegularFile(p))

  /** A directory of its own with zlib in it as the library `name`. */
  private def withLibrary(name: String): Path = {
    assume(sys.props("os.name").startsWith("Linux") && zlib.nonEmpty, "zlib is the system's on Linux")
    val dir = Files.createTempDirectory("native-library-spec")
    Files.copy(zlib.get, dir.resolve(System.mapLibraryName(name)), StandardCopyOption.REPLACE_EXISTING)
    dir
  }

  "NativeLibrary" should {
    "load a library from the directories it is given, under the name the JVM gives it, once" in {
      val dir = withLibrary("everyui_spec_load")
      val empty = Files.createTempDirectory("native-library-spec-empty")
      NativeLibrary.load("everyui_spec_load", Seq(empty, dir)) shouldBe Right(dir.resolve("libeveryui_spec_load.so").toAbsolutePath)
      // a second asks nothing of the directories
      NativeLibrary.load("everyui_spec_load", Nil) shouldBe Right(dir.resolve("libeveryui_spec_load.so").toAbsolutePath)
    }

    "open a library's symbols for FFM" in {
      val dir = withLibrary("everyui_spec_lookup")
      val lookup: Either[String, SymbolLookup] = NativeLibrary.lookup("everyui_spec_lookup", Seq(dir))
      lookup.isRight shouldBe true
      lookup.toOption.get.find("zlibVersion").isPresent shouldBe true
      lookup.toOption.get.find("everyui_no_such_symbol").isPresent shouldBe false
    }

    "say where it looked for a library that is not there" in {
      val empty = Files.createTempDirectory("native-library-spec-none")
      val missing = NativeLibrary.load("everyui_spec_missing", Seq(empty))
      missing.isLeft shouldBe true
      missing.left.toOption.get should include(System.mapLibraryName("everyui_spec_missing"))
      missing.left.toOption.get should include(empty.toString)
      NativeLibrary.lookup("everyui_spec_missing", Seq(empty)).isLeft shouldBe true
      NativeLibrary.load("everyui_spec_missing", Nil).left.toOption.get should include("java.library.path")
    }

    "say why a file that is no library does not load" in {
      assume(sys.props("os.name").startsWith("Linux"), "the name is Linux's")
      val dir = Files.createTempDirectory("native-library-spec-text")
      Files.writeString(dir.resolve("libeveryui_spec_text.so"), "not a library")
      NativeLibrary.load("everyui_spec_text", Seq(dir)).left.toOption.get should include("did not load")
      NativeLibrary.lookup("everyui_spec_text", Seq(dir)).left.toOption.get should include("did not open")
    }

    "look in java.library.path and the Qt layer's directory" in {
      val dirs = NativeLibrary.directories
      Option(System.getProperty("java.library.path")).toSeq.flatMap(_.split(java.io.File.pathSeparator))
        .filter(_.trim.nonEmpty).foreach(d => dirs should contain(Paths.get(d.trim)))
    }
  }
}
