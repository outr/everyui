package everyui.render

import java.io.File
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The launcher's pictures kept on the device: drawn offline and after a restart, fetched again once they are old, the
  * last good one kept where that fails, bounded, and gone once nothing uses them. The clock and the network are the
  * spec's own. */
class PictureStoreSpec extends AnyWordSpec with Matchers {
  private final class Rig(mostFiles: Int = 64, mostBytes: Long = 1000000L) {
    val folder: File = Files.createTempDirectory("everyui-pictures").toFile
    var now: Long = 1700000000000L
    var online: Map[String, String] = Map.empty
    var asked: Vector[String] = Vector.empty

    /** The store as a process has it: another is the app started again. */
    def store(): PictureStore = new PictureStore(folder, url => {
      asked = asked :+ url
      online.get(url).map(_.getBytes("UTF-8"))
    }, () => now, mostFiles, mostBytes)

    def files: Int = folder.listFiles().length

    def done(): Unit = {
      folder.listFiles().foreach(_.delete())
      folder.delete()
    }
  }

  private def rig(test: Rig => Unit, mostFiles: Int = 64, mostBytes: Long = 1000000L): Unit = {
    val r = new Rig(mostFiles, mostBytes)
    try test(r) finally r.done()
  }

  private def words(p: Option[KeptPicture]): Option[String] = p.map(k => new String(k.bytes, "UTF-8"))

  "A picture by address" should {
    "be fetched once, and drawn offline after a restart" in rig { r =>
      r.online = Map("a" -> "ada")
      val store = r.store()
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada")
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada")
      r.asked shouldBe Vector("a")
      r.online = Map.empty
      words(r.store().picture("a", mayFetch = true)) shouldBe Some("ada")
      r.asked shouldBe Vector("a")
      r.files shouldBe 1
    }
    "be fetched again once it is old, and stay as it was last where that fails" in rig { r =>
      r.online = Map("a" -> "ada")
      val store = r.store()
      store.picture("a", mayFetch = true)
      r.now += PictureStore.fresh
      r.online = Map.empty
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada")
      r.asked should have size 2
      // not asked for again at once
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada")
      r.asked should have size 2
      r.now += PictureStore.later
      r.online = Map("a" -> "ada, later")
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada, later")
      words(r.store().picture("a", mayFetch = false)) shouldBe Some("ada, later")
      r.files shouldBe 1
    }
    "be none while it cannot be had, and asked for again soon" in rig { r =>
      val store = r.store()
      store.picture("a", mayFetch = true) shouldBe None
      r.online = Map("a" -> "ada")
      store.picture("a", mayFetch = true) shouldBe None
      r.now += PictureStore.soon
      words(store.picture("a", mayFetch = true)) shouldBe Some("ada")
    }
    "not be fetched where it may not be" in rig { r =>
      r.online = Map("a" -> "ada")
      r.store().picture("a", mayFetch = false) shouldBe None
      r.asked shouldBe empty
    }
    "be nothing kept where its file is cut short" in rig { r =>
      r.online = Map("a" -> "ada")
      r.store().picture("a", mayFetch = true)
      Files.write(r.folder.listFiles().head.toPath, Array[Byte](1, 2, 3))
      r.store().picture("a", mayFetch = false) shouldBe None
      words(r.store().picture("a", mayFetch = true)) shouldBe Some("ada")
    }
  }

  "The pictures kept" should {
    "be no more than their most, those used last" in rig({ r =>
      r.online = Map("a" -> "ada", "b" -> "bea", "c" -> "cy")
      val store = r.store()
      store.picture("a", mayFetch = true)
      r.now += 10000L
      store.picture("b", mayFetch = true)
      r.now += 10000L
      store.picture("a", mayFetch = true)
      r.now += 10000L
      store.picture("c", mayFetch = true)
      r.files shouldBe 2
      words(store.picture("a", mayFetch = false)) shouldBe Some("ada")
      store.picture("b", mayFetch = false) shouldBe None
      words(store.picture("c", mayFetch = false)) shouldBe Some("cy")
    }, mostFiles = 2)
    "be no more than their most bytes" in rig({ r =>
      r.online = Map("a" -> "x" * 60, "b" -> "y" * 60)
      val store = r.store()
      store.picture("a", mayFetch = true)
      r.now += 10000L
      store.picture("b", mayFetch = true)
      store.picture("a", mayFetch = false) shouldBe None
      words(store.picture("b", mayFetch = false)) shouldBe Some("y" * 60)
    }, mostBytes = 100L)
    "go once nothing has used them for long, or as the app drops them" in rig { r =>
      r.online = Map("a" -> "ada", "b" -> "bea")
      val store = r.store()
      store.picture("a", mayFetch = true)
      r.now += PictureStore.unused + 1000L
      store.picture("b", mayFetch = true)
      store.picture("a", mayFetch = false) shouldBe None
      store.drop(Set("b", "never kept"))
      r.files shouldBe 0
    }
  }
}
