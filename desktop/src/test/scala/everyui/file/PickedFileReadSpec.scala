package everyui.file

import everyui.FxSpec
import everyui.async.Task
import everyui.render.FileAccess

import java.io.File

/** A picked file read a piece at a time (`PickedFile.read`), for a file too big to hold whole (Voidcraft sends uploads
  * of up to 4 GB in 32 MB requests): on the desktop each piece is a positioned read of the file, and the pieces, the
  * last one short, put together are what `bytes` reads whole; a read past the end is empty. A file held already (a
  * paste's picture) has its pieces taken from its bytes. */
class PickedFileReadSpec extends FxSpec {
  // a few megabytes, not a whole number of pieces, each byte told apart from its neighbours
  private val content: Array[Byte] = Array.tabulate[Byte](3 * 1024 * 1024 + 12345)(i => ((i * 31 + i / 251) & 0xff).toByte)

  private lazy val file: File = {
    val dir = java.nio.file.Files.createTempDirectory("picked-read").toFile
    dir.deleteOnExit()
    val f = new File(dir, "big.bin")
    f.deleteOnExit()
    java.nio.file.Files.write(f.toPath, content)
    f
  }

  // what `task` completes with, on the FX thread as it would be
  private def completed(task: Task[Array[Byte]]): Array[Byte] = {
    var got: Option[Array[Byte]] = None
    fx(task.map(b => got = Some(b)).startUnit())
    eventually(got.nonEmpty) shouldBe true
    got.get
  }

  // the file read in pieces of `size`, in order, until one comes back empty
  private def inPieces(f: PickedFile, size: Int): (List[Int], Array[Byte]) = {
    var at = 0L
    var lengths: List[Int] = Nil
    val out = new java.io.ByteArrayOutputStream()
    var more = true
    while (more) {
      val piece = completed(f.read(at, size))
      lengths :+= piece.length
      out.write(piece)
      at += piece.length
      more = piece.nonEmpty
    }
    (lengths, out.toByteArray)
  }

  "A picked file on the desktop" should {
    "read in pieces what it reads whole, the last piece short and a read past the end empty" in {
      val picked = FileAccess.picked(file)
      picked.size shouldBe content.length.toLong
      picked.pieces.isDefined shouldBe true
      val whole = completed(picked.bytes)
      val piece = 1024 * 1024
      val (lengths, joined) = inPieces(picked, piece)
      lengths shouldBe List(piece, piece, piece, 12345, 0)
      java.util.Arrays.equals(joined, whole) shouldBe true
      java.util.Arrays.equals(joined, content) shouldBe true
      completed(picked.read(content.length.toLong, piece)).length shouldBe 0
      completed(picked.read(content.length.toLong + 5000L, piece)).length shouldBe 0
    }

    "read a piece anywhere, in any order" in {
      val picked = FileAccess.picked(file)
      completed(picked.read(2000000L, 777)).toList shouldBe content.slice(2000000, 2000777).toList
      completed(picked.read(10L, 20)).toList shouldBe content.slice(10, 30).toList
      completed(picked.read(content.length.toLong - 3L, 100)).toList shouldBe content.takeRight(3).toList
    }

    "read a piece where it lies, without the rest of the file" in {
      FileAccess.piece(file.toPath, 1234567L, 4096).toList shouldBe content.slice(1234567, 1234567 + 4096).toList
      FileAccess.piece(file.toPath, content.length.toLong - 10L, 4096).length shouldBe 10
      FileAccess.piece(file.toPath, content.length.toLong, 4096).length shouldBe 0
    }
  }

  "A picked file held already" should {
    "take its pieces from its bytes" in {
      val held = PickedFile("held.bin", content.length.toLong, "application/octet-stream", Task.pure(content))
      val (lengths, joined) = inPieces(held, 1024 * 1024)
      lengths shouldBe List(1024 * 1024, 1024 * 1024, 1024 * 1024, 12345, 0)
      java.util.Arrays.equals(joined, content) shouldBe true
      completed(held.read(content.length.toLong + 1L, 10)).length shouldBe 0
      completed(held.read(5L, 0)).length shouldBe 0
    }
  }
}
