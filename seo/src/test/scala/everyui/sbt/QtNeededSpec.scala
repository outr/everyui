package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a part of the Qt layer may not need directly (QtNeeded), read from its ELF `NEEDED` entries (Elf): the media
  * library no Qt PDF (its own library has it, loaded by name, so a machine without Qt PDF still plays), the core's no
  * Qt Multimedia, WebEngine or PDF, a Scala Native binary no WebEngine or PDF. Read from libraries g++ builds here, one
  * linked with libz and one not, standing in for a library linked with Qt PDF and one without. */
class QtNeededSpec extends AnyWordSpec with Matchers {
  private lazy val dir: File = java.nio.file.Files.createTempDirectory("everyui-qt-needed").toFile

  /** A shared library of one function, linked with `libs`. */
  private def library(name: String, libs: Seq[String]): File = {
    val src = new File(dir, name + ".c")
    java.nio.file.Files.write(src.toPath, "int f(void) { return 1; }\n".getBytes("UTF-8"))
    val so = new File(dir, "lib" + name + ".so")
    val code = scala.sys.process.Process(Seq("g++", "-x", "c", "-shared", "-fPIC", src.getPath, "-o", so.getPath,
      "-Wl,--no-as-needed") ++ libs).!
    code shouldBe 0
    so
  }

  "The Qt layer's libraries" should {
    "read what a library needs from its ELF header" in {
      val linked = library("linked", Seq("-lz"))
      val plain = library("plain", Nil)
      QtNeeded.needs(linked, Seq("libz")) shouldBe Seq("libz.so.1")
      QtNeeded.needs(plain, Seq("libz")) shouldBe Nil
      // (no ELF file: nothing)
      QtNeeded.needs(new File(dir, "linked.c"), Seq("libz")) shouldBe Nil
    }
    "fail, naming it, where a library needs what it is to open by name" in {
      val linked = library("needs", Seq("-lz"))
      val e = intercept[IllegalStateException](QtNeeded.check(linked, Seq("libz"), "The media library"))
      e.getMessage should include("The media library (libneeds.so) needs libz.so.1 directly")
      QtNeeded.check(library("clean", Nil), Seq("libz"), "The media library")
    }
    "keep Qt PDF out of the media library, the core's and the binary" in {
      QtNeeded.forbidden("everyui_qt_media") should contain("libQt6Pdf")
      QtNeeded.forbidden("everyui_qt_media") should not contain "libQt6Multimedia"
      QtNeeded.forbidden("everyui_qt") should contain allOf("libQt6Pdf", "libQt6Multimedia", "libQt6WebEngine")
      QtNeeded.forbidden("everyui_qt_pdf") should not contain "libQt6Pdf"
      QtNeeded.binary should contain allOf("libQt6Pdf", "libQt6WebEngine")
      QtNeeded.binary should not contain "libQt6Multimedia"
    }
  }
}
