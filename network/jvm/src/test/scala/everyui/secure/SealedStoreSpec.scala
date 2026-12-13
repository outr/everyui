package everyui.secure

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import rapid.Task

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.duration.DurationInt
import scala.jdk.CollectionConverters.*

/** The sealed record store on the JVM's files, over a sealing of the spec's own: records kept, read, forgotten, listed
  * and cleared; nothing plain on the disk; a record replaced in one step, with nothing left behind and the old one kept
  * where a write fails; the calls made in the order they were called, however their tasks are run; and records the size
  * a large group's state reaches (2 MB). */
class SealedStoreSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val root = Files.createTempDirectory("sealed-store-spec").toFile

  override def beforeAll(): Unit = SealedStore.directory = new File(root, "sealed").getPath

  override def afterAll(): Unit = {
    SealedStore.directory = ""
    delete(root)
  }

  // A stand-in for SecureKeys: the key's tag, a nonce, and the bytes run through a stream made of both, so the same
  // bytes seal differently each time and nothing of them shows; it opens only under the key it was sealed with.
  private val random = new java.util.Random(7L)
  private def tag(key: String): Array[Byte] = {
    val h = key.hashCode
    Array(((h >> 24) & 0xff).toByte, ((h >> 16) & 0xff).toByte, ((h >> 8) & 0xff).toByte, (h & 0xff).toByte)
  }
  private def stream(nonce: Array[Byte], i: Int): Byte = (nonce(i % nonce.length) ^ (i * 31) ^ (i >> 8) ^ 0x5a).toByte
  private def fakeSeal(key: String, plain: Array[Byte]): Array[Byte] = {
    val nonce = new Array[Byte](12)
    random.synchronized(random.nextBytes(nonce))
    val body = plain.indices.map(i => (plain(i) ^ stream(nonce, i)).toByte).toArray
    tag(key) ++ nonce ++ body
  }
  private def fakeOpen(key: String, box: Array[Byte]): Array[Byte] = {
    if (box.length < 16 || !box.take(4).sameElements(tag(key))) throw new IllegalStateException("Not sealed under " + key)
    val nonce = box.slice(4, 16)
    val body = box.drop(16)
    body.indices.map(i => (body(i) ^ stream(nonce, i)).toByte).toArray
  }

  private def store(name: String, key: String = "conversation-key"): SealedStore =
    new SealedStore(name, key, (k, p) => Task(fakeSeal(k, p)), (k, s) => Task(fakeOpen(k, s)))

  private def folder(name: String): File = new File(SealedStore.directory, name)
  private def bytes(s: String): Array[Byte] = s.getBytes("UTF-8")
  private def text(b: Array[Byte]): String = new String(b, "UTF-8")
  private def contains(haystack: Array[Byte], needle: Array[Byte]): Boolean =
    haystack.indices.exists(i => i + needle.length <= haystack.length && haystack.slice(i, i + needle.length).sameElements(needle))
  private def delete(f: File): Unit = {
    Option(f.listFiles()).getOrElse(Array.empty[File]).foreach(delete)
    f.delete()
  }

  "A SealedStore" should {
    "keep, read, forget, list and clear its records" in {
      val s = store("basics")
      s.get("a").sync() shouldBe None
      s.put("a", bytes("first")).sync()
      s.put("b", bytes("second")).sync()
      text(s.get("a").sync().get) shouldBe "first"
      text(s.get("b").sync().get) shouldBe "second"
      s.ids.sync().sorted shouldBe List("a", "b")
      s.put("a", bytes("first again")).sync()
      text(s.get("a").sync().get) shouldBe "first again"
      s.delete("a").sync()
      s.get("a").sync() shouldBe None
      s.delete("a").sync()   // forgetting one that is not there is not an error
      s.ids.sync() shouldBe List("b")
      s.clear().sync()
      s.ids.sync() shouldBe Nil
      s.get("b").sync() shouldBe None
    }

    "keep each store's records apart" in {
      val one = store("apart-one")
      val two = store("apart-two")
      one.put("x", bytes("one's")).sync()
      two.put("x", bytes("two's")).sync()
      text(one.get("x").sync().get) shouldBe "one's"
      text(two.get("x").sync().get) shouldBe "two's"
      one.clear().sync()
      text(two.get("x").sync().get) shouldBe "two's"
    }

    "keep an empty record" in {
      val s = store("empty")
      s.put("nothing", Array.empty[Byte]).sync()
      s.get("nothing").sync().map(_.length) shouldBe Some(0)
    }

    "write nothing plain to the disk" in {
      val s = store("plain")
      val secret = bytes("the decrypted copy of a conversation nobody else may read, " * 20)
      s.put("conv-01", secret).sync()
      val onDisk = Files.readAllBytes(new File(folder("plain"), "conv-01").toPath)
      onDisk.length should be > secret.length
      contains(onDisk, bytes("decrypted")) shouldBe false
      contains(onDisk, bytes("conversation")) shouldBe false
      contains(onDisk, bytes("plain/conv-01")) shouldBe false   // the id sealed with it is sealed too
      text(s.get("conv-01").sync().get) shouldBe text(secret)
    }

    "fail to open a record under another key, or moved to another id" in {
      store("keys", "key-one").put("r", bytes("sealed under one")).sync()
      store("keys", "key-two").get("r").attempt.sync().isFailure shouldBe true
      val dir = folder("keys")
      Files.copy(new File(dir, "r").toPath, new File(dir, "s").toPath)
      store("keys", "key-one").get("s").attempt.sync().isFailure shouldBe true
      text(store("keys", "key-one").get("r").sync().get) shouldBe "sealed under one"
    }

    "refuse ids and names that are not opaque words" in {
      val s = store("refused")
      List("", "../escape", "a/b", "with space", ".hidden", "naïve", "x" * 129).foreach { id =>
        s.put(id, bytes("no")).attempt.sync().isFailure shouldBe true
        s.get(id).attempt.sync().isFailure shouldBe true
        s.delete(id).attempt.sync().isFailure shouldBe true
      }
      store("../outside").put("a", bytes("no")).attempt.sync().isFailure shouldBe true
      store("../outside").ids.attempt.sync().isFailure shouldBe true
      new File(SealedStore.directory).getParentFile.listFiles().map(_.getName) should not contain "outside"
      s.ids.sync() shouldBe Nil
    }

    "replace a record in one step, leaving no temporary file behind" in {
      val s = store("replace")
      (1 to 50).foreach(i => s.put("state", bytes("version " + i)).sync())
      text(s.get("state").sync().get) shouldBe "version 50"
      folder("replace").listFiles().map(_.getName).toList shouldBe List("state")
    }

    "keep the old record where a write fails as it is sealed" in {
      val failing = new java.util.concurrent.atomic.AtomicBoolean(false)
      val s = new SealedStore("seal-fails", "k",
        (k, p) => Task { if (failing.get) throw new IllegalStateException("the sealing failed"); fakeSeal(k, p) },
        (k, box) => Task(fakeOpen(k, box)))
      s.put("r", bytes("old")).sync()
      failing.set(true)
      s.put("r", bytes("new")).attempt.sync().isFailure shouldBe true
      failing.set(false)
      text(s.get("r").sync().get) shouldBe "old"
      folder("seal-fails").listFiles().map(_.getName).toList shouldBe List("r")
    }

    "keep the old record, and leave nothing behind, where the record cannot be put in place" in {
      val s = store("rename-fails")
      s.put("r", bytes("old")).sync()
      // a directory with something in it where the record would go: no rename replaces it
      val blocker = new File(folder("rename-fails"), "blocked")
      new File(blocker, "inside").mkdirs()
      s.put("blocked", bytes("never")).attempt.sync().isFailure shouldBe true
      folder("rename-fails").listFiles().map(_.getName).toList.sorted shouldBe List("blocked", "r")
      text(s.get("r").sync().get) shouldBe "old"
    }

    "read the old record past a write cut short, and sweep away what it left" in {
      // a run of the app that was killed mid-write: its record as it was, and the start of a temporary file beside it
      val before = store("crashed")
      before.put("r", bytes("as it was")).sync()
      val box = Files.readAllBytes(new File(folder("crashed"), "r").toPath)
      val previous = SealedStore.directory
      SealedStore.directory = new File(root, "after-crash").getPath
      try {
        val dir = folder("crashed")
        dir.mkdirs()
        Files.write(new File(dir, "r").toPath, box)
        Files.write(new File(dir, ".r.0f1e2d3c.tmp").toPath, box.take(box.length / 2))
        val after = store("crashed")
        text(after.get("r").sync().get) shouldBe "as it was"
        after.ids.sync() shouldBe List("r")
        dir.listFiles().map(_.getName).toList shouldBe List("r")
      } finally SealedStore.directory = previous
    }

    "make its calls in the order they were called, however their tasks are run" in {
      val sealedInOrder = new ConcurrentLinkedQueue[String]()
      val s = new SealedStore("ordered", "k",
        (k, p) => Task.sleep(random.synchronized(random.nextInt(4)).millis).map { _ =>
          // (what is sealed is the record framed: three bytes and "ordered/id-N" before the value)
          sealedInOrder.add(text(p.drop(3 + "ordered/id-0".length)))
          fakeSeal(k, p)
        },
        (k, box) => Task(fakeOpen(k, box)))
      val asked = (1 to 60).map(i => "write " + i)
      val ids = (1 to 60).map(i => "id-" + (i % 3))
      val puts = asked.zip(ids).map { case (value, id) => s.put(id, bytes(value)) }
      // a read called after them reads what the last of them wrote, though none of their tasks has been run yet
      val read = s.get("id-0")
      puts.reverse.foreach(_.sync())
      text(read.sync().get) shouldBe "write 60"
      sealedInOrder.asScala.toList shouldBe asked.toList
      text(s.get("id-1").sync().get) shouldBe "write 58"
      text(s.get("id-2").sync().get) shouldBe "write 59"
    }

    "keep one order for one store under concurrent callers" in {
      val s = store("callers")
      val wrong = new ConcurrentLinkedQueue[String]()
      val threads = (1 to 8).map { t =>
        new Thread(() => (1 to 25).foreach { i =>
          val value = "caller " + t + " write " + i
          s.put("c" + t, bytes(value)).sync()
          // each caller reads its own last write back, whatever the others are doing
          val read = s.get("c" + t).sync().map(text)
          if (!read.contains(value)) wrong.add("caller " + t + " read " + read + " after " + value)
        })
      }
      threads.foreach(_.start())
      threads.foreach(_.join())
      wrong.asScala.toList shouldBe Nil
      s.ids.sync().sorted shouldBe (1 to 8).map("c" + _).toList.sorted
      (1 to 8).foreach(t => text(s.get("c" + t).sync().get) shouldBe "caller " + t + " write 25")
      folder("callers").listFiles().exists(_.getName.endsWith(".tmp")) shouldBe false
    }

    "keep records of 2 MB" in {
      val s = store("large")
      val first = new Array[Byte](2 * 1024 * 1024)
      val second = new Array[Byte](2 * 1024 * 1024)
      random.synchronized {
        random.nextBytes(first)
        random.nextBytes(second)
      }
      s.put("group-state", first).sync()
      s.get("group-state").sync().get.sameElements(first) shouldBe true
      s.put("group-state", second).sync()
      s.get("group-state").sync().get.sameElements(second) shouldBe true
      new File(folder("large"), "group-state").length() should be >= second.length.toLong
      folder("large").listFiles().map(_.getName).toList shouldBe List("group-state")
    }
  }
}
