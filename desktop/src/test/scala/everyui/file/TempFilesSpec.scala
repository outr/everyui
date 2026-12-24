package everyui.file

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.file.Files as Nio
import java.nio.file.attribute.PosixFilePermissions

/** A run's own files in the temporary directory (`TempFiles`, `RunFiles`), here one of the spec's own: a directory only
  * its user can read, named for its process, and what killed runs left deleted as the app starts, never what may be in
  * use, what is not named exactly so, or what a symbolic link leads to. On the JVM and on Scala Native. */
class TempFilesSpec extends AnyWordSpec with Matchers {
  // the processes running, of those the spec names: this one, 40, and 50
  private def files(root: File): RunFiles = TempFiles(40L, Set(40L, 50L).contains, root)
  private val here = if (TempFiles.namespace.isEmpty) "" else "." + TempFiles.namespace

  private def inRoot(f: File => Unit): Unit = {
    val root = Nio.createTempDirectory("eui-temp-files").toFile
    try f(root) finally remove(root)
  }
  private def remove(f: File): Unit = {
    if (f.isDirectory && !Nio.isSymbolicLink(f.toPath)) f.listFiles().foreach(remove)
    Nio.deleteIfExists(f.toPath)
    ()
  }
  private def file(dir: File, name: String): File = {
    val f = new File(dir, name)
    Nio.write(f.toPath, Array[Byte](1, 2, 3))
    f
  }
  private def directory(root: File, name: String, holding: String = "everyui-1.png"): File = {
    val dir = new File(root, name)
    dir.mkdir()
    file(dir, holding)
    dir
  }

  "A run's files" should {
    "be in one directory named for the run, which only its user can read" in inRoot { root =>
      val dir = files(root).directory()
      dir.getParentFile shouldBe root
      dir.getName should startWith("everyui-sources-40" + here + "-")
      PosixFilePermissions.toString(Nio.getPosixFilePermissions(dir.toPath)) shouldBe "rwx------"
    }
    "be in the same one each time, made again where the system cleared it away" in inRoot { root =>
      val kept = files(root)
      val dir = kept.directory()
      kept.directory() shouldBe dir
      dir.delete()
      kept.directory().isDirectory shouldBe true
    }
  }

  "What killed runs left" should {
    "be deleted: their directories, an earlier process's of this number too, and pastes kept before 0.1.109" in inRoot { root =>
      val left = List(directory(root, "everyui-sources-41" + here + "-7"), directory(root, "everyui-sources-40" + here + "-8"),
        file(root, "everyui-paste-41-1.png"))
      files(root).clear()
      left.filter(_.exists) shouldBe Nil
      root.list().toList shouldBe Nil
    }
    "leave what is this run's, another running app's, another container's, or a version before's with no process named" in
      inRoot { root =>
        val kept = files(root)
        val own = file(kept.directory(), "everyui-2.png")
        val others = List(directory(root, "everyui-sources-50" + here + "-9"), directory(root, "everyui-sources-41.12345-9"),
          directory(root, "everyui-sources8812"), file(root, "everyui-paste-50-1.png"))
        kept.clear()
        (own :: others).filterNot(_.exists) shouldBe Nil
        others.filter(_.isDirectory).foreach(_.list().length shouldBe 1)
      }
    "leave what is not named exactly so, and what is not EveryUI's in a directory that is" in inRoot { root =>
      val others = List(file(root, "everyui-paste-notes.png"), file(root, "everyui-paste-41-1.png.txt"),
        file(root, "my-everyui-paste-41-1.png"), directory(root, "everyui-sources-41" + here + "-7-copy"))
      val foreign = directory(root, "everyui-sources-41" + here + "-7", holding = "notes.txt")
      files(root).clear()
      others.filterNot(_.exists) shouldBe Nil
      foreign.list().toList shouldBe List("notes.txt")
    }
    "never be reached through a symbolic link" in inRoot { root =>
      val away = new File(root, "away")
      away.mkdir()
      val target = file(away, "everyui-1.png")
      val whole = new File(root, "everyui-sources-41" + here + "-7")
      Nio.createSymbolicLink(whole.toPath, away.toPath)
      val paste = new File(root, "everyui-paste-41-1.png")
      Nio.createSymbolicLink(paste.toPath, target.toPath)
      files(root).clear()
      target.exists shouldBe true
      Nio.isSymbolicLink(whole.toPath) shouldBe true
      Nio.isSymbolicLink(paste.toPath) shouldBe true
    }
  }

  "A plain file" should {
    "be told from a symbolic link with no java.nio.file, which Android 7 has none of" in inRoot { root =>
      val f = file(root, "a.png")
      val link = new File(root, "b.png")
      Nio.createSymbolicLink(link.toPath, f.toPath)
      RunFiles.plain(f) shouldBe true
      RunFiles.plain(link) shouldBe false
    }
  }
}
