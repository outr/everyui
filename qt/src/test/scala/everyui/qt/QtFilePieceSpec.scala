package everyui.qt

import everyui.render.FileAccess
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.file.Files

/** A picked file read a piece at a time on Qt (`PickedFile.read`): each piece a seek and a read of the file
  * (`FileAccess.piece`, a RandomAccessFile on both editions), the pieces put together the whole file, the last short
  * and one past the end empty. */
class QtFilePieceSpec extends AnyWordSpec with Matchers {
  private val content: Array[Byte] = Array.tabulate[Byte](2 * 1024 * 1024 + 999)(i => ((i * 17 + i / 509) & 0xff).toByte)

  private def withFile[T](f: File => T): T = {
    val dir = Files.createTempDirectory("everyui-qt-piece").toFile
    val made = new File(dir, "big.bin")
    Files.write(made.toPath, content)
    try f(made)
    finally {
      made.delete()
      dir.delete()
    }
  }

  "A picked file on Qt" should {
    "read in pieces what it holds whole, the last piece short and a read past the end empty" in withFile { file =>
      FileAccess.file(file).pieces.isDefined shouldBe true
      val size = 512 * 1024
      var at = 0L
      var lengths: List[Int] = Nil
      val out = new java.io.ByteArrayOutputStream()
      var more = true
      while (more) {
        val piece = FileAccess.piece(file, at, size)
        lengths :+= piece.length
        out.write(piece)
        at += piece.length
        more = piece.nonEmpty
      }
      lengths shouldBe List(size, size, size, size, 999, 0)
      java.util.Arrays.equals(out.toByteArray, content) shouldBe true
      FileAccess.piece(file, content.length.toLong + 100L, size).length shouldBe 0
      FileAccess.piece(file, 1500000L, 33).toList shouldBe content.slice(1500000, 1500033).toList
    }
  }
}
