package everyui.render

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.{ByteArrayInputStream, File, IOException, InputStream}
import java.nio.channels.FileChannel
import java.nio.file.{Files, StandardOpenOption}

/** A document picked on Android read a piece at a time (`PickedFile.read`, `DocumentPieces`): a file's descriptor read
  * where each piece lies, and a pipe's (a provider making the bytes as they are read, which no channel seeks in) read
  * forward through one stream kept open, opened again only for a piece behind where it is. Either way the pieces put
  * together are the whole document, the last short and one past the end empty. */
class DocumentPiecesSpec extends AnyWordSpec with Matchers {
  private val content: Array[Byte] = Array.tabulate[Byte](3 * 1024 * 1024 + 4321)(i => ((i * 13 + i / 317) & 0xff).toByte)
  private val piece = 1024 * 1024

  // a stand-in provider's stream that counts how often it is opened and closed, and hands out at most `step` bytes a read
  private class Provider(step: Int) {
    var opened = 0
    var closed = 0
    def open(): InputStream = {
      opened += 1
      new ByteArrayInputStream(content) {
        override def read(b: Array[Byte], off: Int, len: Int): Int = super.read(b, off, math.min(len, step))
        override def skip(n: Long): Long = 0L   // a pipe passes over nothing; it is read through
        override def close(): Unit = {
          closed += 1
          super.close()
        }
      }
    }
  }

  private def withFile[T](f: File => T): T = {
    val dir = Files.createTempDirectory("everyui-document").toFile
    val made = new File(dir, "document.bin")
    Files.write(made.toPath, content)
    try f(made)
    finally {
      made.delete()
      dir.delete()
    }
  }

  private def allOf(pieces: DocumentPieces): (List[Int], Array[Byte]) = {
    var at = 0L
    var lengths: List[Int] = Nil
    val out = new java.io.ByteArrayOutputStream()
    var more = true
    while (more) {
      val got = pieces.read(at, piece)
      lengths :+= got.length
      out.write(got)
      at += got.length
      more = got.nonEmpty
    }
    (lengths, out.toByteArray)
  }

  "A document whose descriptor is a file" should {
    "be read where each piece lies, never through its stream" in withFile { file =>
      val provider = new Provider(65536)
      val pieces = new DocumentPieces(() => Some(FileChannel.open(file.toPath, StandardOpenOption.READ)), () => provider.open())
      val (lengths, joined) = allOf(pieces)
      lengths shouldBe List(piece, piece, piece, 4321, 0)
      java.util.Arrays.equals(joined, content) shouldBe true
      pieces.read(2500000L, 100).toList shouldBe content.slice(2500000, 2500100).toList
      pieces.read(content.length.toLong + 10L, 100).length shouldBe 0
      provider.opened shouldBe 0
    }
  }

  "A document whose descriptor is a pipe" should {
    "be read forward through one stream, in pieces as long as asked though the pipe gives less a read" in {
      val provider = new Provider(4000)
      val pieces = new DocumentPieces(() => None, () => provider.open())
      val (lengths, joined) = allOf(pieces)
      lengths shouldBe List(piece, piece, piece, 4321, 0)
      java.util.Arrays.equals(joined, content) shouldBe true
      // the stream that ran out was let go, and the read past the end opened one more and let it go too
      provider.opened shouldBe 2
      provider.closed shouldBe 2
    }

    "skip ahead on the stream it has, and open it again only for a piece behind it" in {
      val provider = new Provider(8192)
      val pieces = new DocumentPieces(() => None, () => provider.open())
      pieces.read(100L, 50).toList shouldBe content.slice(100, 150).toList
      pieces.read(2000000L, 50).toList shouldBe content.slice(2000000, 2000050).toList
      provider.opened shouldBe 1
      pieces.read(500L, 50).toList shouldBe content.slice(500, 550).toList
      provider.opened shouldBe 2
      provider.closed shouldBe 1
      pieces.read(content.length.toLong - 5L, 50).length shouldBe 5
      pieces.read(content.length.toLong, 50).length shouldBe 0
      pieces.close()
    }

    "be read forward where its descriptor cannot be opened, or will not seek" in withFile { file =>
      val refused = new Provider(65536)
      val unopened = new DocumentPieces(() => throw new IOException("no descriptor"), () => refused.open())
      unopened.read(1000L, 10).toList shouldBe content.slice(1000, 1010).toList
      refused.opened shouldBe 1
      val unseekable = new Provider(65536)
      var asked = 0
      val stubborn = new DocumentPieces(() => {
        asked += 1
        val c = FileChannel.open(file.toPath, StandardOpenOption.READ)
        c.close()   // a positioned read of it fails, as one of a pipe does
        Some(c)
      }, () => unseekable.open())
      stubborn.read(1000L, 10).toList shouldBe content.slice(1000, 1010).toList
      stubborn.read(2000L, 10).toList shouldBe content.slice(2000, 2010).toList
      // found once to be no file, it is not asked for a channel again
      asked shouldBe 1
      unseekable.opened shouldBe 1
    }
  }
}
