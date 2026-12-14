package everyui.secure

import everyui.tray.QuietBus
import org.scalatest.{BeforeAndAfterAll, BeforeAndAfterEach}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import rapid.Task

import java.io.File

/** A desktop's SecureKeys (the JVM's and Scala Native's, over `WrappedKeys`): sealed bytes open under their key and no
  * other, a byte changed or cut refuses to open, a key forgotten opens nothing it sealed; with no store reachable every
  * call is refused unless the app allows plain keys, and then they are files of their own; and the Secret Service on a
  * bus of the spec's own, with a Secret Service of its own (`FakeSecretService`), its keyring locked and unlocked by a
  * prompt the person answers or dismisses, and as GNOME Keyring with no keyring and no prompter (Unavailable), a prompt
  * that cannot be shown (Unavailable after it, plain keys taking over where allowed) and one the person dismissed. Nothing
  * reaches the person's session bus (the bus's path is passed to the store explicitly) or their files (the key files go
  * to a directory of the spec's own). */
class SecureKeysSpec extends AnyWordSpec with Matchers with BeforeAndAfterEach with BeforeAndAfterAll {
  private val scratch: File = {
    val dir = new File("/data/storage/everyui-scratch/secure")
    dir.mkdirs()
    java.nio.file.Files.createTempDirectory(dir.toPath, "keys").toFile
  }

  override def beforeEach(): Unit = {
    SecureKeys.directory = new File(scratch, "k" + System.nanoTime()).getPath
    SecureKeys.allowPlain = false
    SecureKeys.app = "everyui-spec"
  }

  override def afterEach(): Unit = {
    SecureKeys.holder = None
    SecureKeys.allowPlain = false
    SecureKeys.app = ""
    SecureKeys.directory = ""
  }

  override def afterAll(): Unit = delete(scratch)

  private def delete(f: File): Unit = {
    Option(f.listFiles()).toList.flatten.foreach(delete)
    f.delete()
  }

  private def run[A](t: Task[A]): A = t.sync()
  private def fails[A](t: Task[A]): String = t.attempt.sync().fold(_.getMessage, v => fail("it did not fail: " + v))

  private def text(n: Int, seed: Long): Array[Byte] = {
    val b = new Array[Byte](n)
    new java.util.Random(seed).nextBytes(b)
    b
  }

  "Sealed bytes" should {
    "open under their key, the nonce first and the tag last, never the same twice" in {
      SecureKeys.holder = Some(new MemoryKeys)
      SecureKeys.kind shouldBe SecureKeyKind.Os
      val p = text(1000, 1L)
      val a = run(SecureKeys.seal("group-1", p))
      val b = run(SecureKeys.seal("group-1", p))
      a.length shouldBe 12 + 1000 + 16
      a.toSeq should not be b.toSeq
      run(SecureKeys.open("group-1", a)).toSeq shouldBe p.toSeq
      run(SecureKeys.open("group-1", b)).toSeq shouldBe p.toSeq
      run(SecureKeys.open("group-1", run(SecureKeys.seal("group-1", Array.emptyByteArray)))).length shouldBe 0
    }
    "open a group's state of 2 MB" in {
      SecureKeys.holder = Some(new MemoryKeys)
      val p = text(2 * 1024 * 1024, 2L)
      run(SecureKeys.open("state", run(SecureKeys.seal("state", p)))).toSeq shouldBe p.toSeq
    }
    "ask the store for a key once" in {
      val store = new MemoryKeys
      SecureKeys.holder = Some(store)
      (1 to 20).foreach(i => run(SecureKeys.seal("once", text(10, i.toLong))))
      store.loads should be <= 2
    }
    "not open under another key" in {
      SecureKeys.holder = Some(new MemoryKeys)
      val box = run(SecureKeys.seal("one", text(64, 3L)))
      run(SecureKeys.seal("two", text(8, 4L)))
      fails(SecureKeys.open("two", box)) should include("do not open")
    }
    "not open with a byte changed, in the nonce, the ciphertext or the tag" in {
      SecureKeys.holder = Some(new MemoryKeys)
      val box = run(SecureKeys.seal("k", text(100, 5L)))
      Seq(0, 11, 12, 60, box.length - 16, box.length - 1).foreach { i =>
        val changed = box.clone()
        changed(i) = (changed(i) ^ 0x80).toByte
        fails(SecureKeys.open("k", changed)) should include("do not open")
      }
    }
    "not open cut short" in {
      SecureKeys.holder = Some(new MemoryKeys)
      val box = run(SecureKeys.seal("k", text(100, 6L)))
      fails(SecureKeys.open("k", box.take(box.length - 1))) should include("do not open")
      fails(SecureKeys.open("k", box.take(27))) should include("shorter than a nonce and a tag")
      fails(SecureKeys.open("k", Array.emptyByteArray)) should include("shorter than a nonce and a tag")
    }
    "not open once their key is forgotten, nor under a key made again of the same name" in {
      val store = new MemoryKeys
      SecureKeys.holder = Some(store)
      val box = run(SecureKeys.seal("gone", text(50, 7L)))
      run(SecureKeys.forget("gone"))
      store.names should not contain "gone"
      fails(SecureKeys.open("gone", box)) should include("There is no key gone")
      run(SecureKeys.seal("gone", text(5, 8L)))
      fails(SecureKeys.open("gone", box)) should include("do not open")
    }
    "refuse a name that is not one" in {
      SecureKeys.holder = Some(new MemoryKeys)
      Seq("", ".hidden", "a/b", "a b", "x" * 129).foreach { n =>
        fails(SecureKeys.seal(n, text(4, 9L))) should include("Not a key's name")
      }
    }
  }

  "With no store reachable" should {
    "refuse every call, and say Unavailable, unless plain keys are allowed" in {
      val store = new MemoryKeys
      store.reachable = false
      SecureKeys.holder = Some(store)
      SecureKeys.kind shouldBe SecureKeyKind.Unavailable
      fails(SecureKeys.seal("k", text(4, 10L))) should include("SecureKeys.allowPlain")
      fails(SecureKeys.open("k", new Array[Byte](40))) should include("SecureKeys.allowPlain")
      fails(SecureKeys.forget("k")) should include("SecureKeys.allowPlain")
      new File(SecureKeys.directory).exists shouldBe false
    }
    "keep plain keys in the app's files where they are allowed, said Plain, the owner's alone" in {
      val store = new MemoryKeys
      store.reachable = false
      SecureKeys.holder = Some(store)
      SecureKeys.allowPlain = true
      SecureKeys.kind shouldBe SecureKeyKind.Plain
      val p = text(300, 11L)
      val box = run(SecureKeys.seal("plain-1", p))
      val file = new File(SecureKeys.directory, "plain-1" + PlainKeys.Suffix)
      file.isFile shouldBe true
      file.length shouldBe 32L
      store.names shouldBe empty
      run(SecureKeys.open("plain-1", box)).toSeq shouldBe p.toSeq
      // owner-only, where the system has POSIX permissions
      val perms = try Some(java.nio.file.Files.getPosixFilePermissions(file.toPath).toString) catch { case _: Throwable => None }
      perms.foreach { p =>
        p should not include "GROUP"
        p should not include "OTHERS"
      }
      run(SecureKeys.forget("plain-1"))
      file.exists shouldBe false
      fails(SecureKeys.open("plain-1", box)) should include("There is no key")
    }
    "keep keys in the system's store, not in files, once it answers, plain keys allowed or not" in {
      val store = new MemoryKeys
      SecureKeys.holder = Some(store)
      SecureKeys.allowPlain = true
      SecureKeys.kind shouldBe SecureKeyKind.Os
      run(SecureKeys.seal("os-1", text(10, 12L)))
      store.names shouldBe Set("os-1")
      new File(SecureKeys.directory, "os-1" + PlainKeys.Suffix).exists shouldBe false
    }
  }

  "The Secret Service" should {
    "keep a key per name in the default collection, in hex, under the app's attributes, found again by another process" in {
      val bus = new QuietBus
      val service = new FakeSecretService(bus)
      try {
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        SecureKeys.kind shouldBe SecureKeyKind.Os
        val p = text(4096, 13L)
        val box = run(SecureKeys.seal("mls-state", p))
        service.items.size shouldBe 1
        val (attributes, secret) = service.items.values.head
        attributes shouldBe Map("xdg:schema" -> SecretServiceKeys.Schema, "application" -> "everyui",
          "app" -> "everyui-spec", "key" -> "mls-state")
        new String(secret, "UTF-8") should fullyMatch regex "[0-9a-f]{64}"
        run(SecureKeys.open("mls-state", box)).toSeq shouldBe p.toSeq
        // another process: a store of its own, nothing held, the same key from the service
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        run(SecureKeys.open("mls-state", box)).toSeq shouldBe p.toSeq
        service.items.size shouldBe 1
        run(SecureKeys.forget("mls-state"))
        service.items shouldBe empty
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        fails(SecureKeys.open("mls-state", box)) should include("There is no key")
      } finally {
        service.stop()
        bus.stop()
      }
    }
    "unlock a locked keyring through its prompt, and fail, saying so, where the person dismisses it" in {
      val bus = new QuietBus
      val service = new FakeSecretService(bus)
      try {
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        val p = text(64, 14L)
        val box = run(SecureKeys.seal("locked", p))
        service.locked = true
        service.dismiss = true
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        fails(SecureKeys.open("locked", box)) should include("dismissed")
        service.prompts shouldBe 1
        service.locked shouldBe true
        service.dismiss = false
        run(SecureKeys.open("locked", box)).toSeq shouldBe p.toSeq
        service.prompts shouldBe 2
        service.locked shouldBe false
        // a keyring locked as a key is first kept is unlocked first too
        service.locked = true
        run(SecureKeys.seal("new-one", p))
        service.prompts shouldBe 3
        service.items.size shouldBe 2
      } finally {
        service.stop()
        bus.stop()
      }
    }
    "be Unavailable where GNOME Keyring has no keyring and no prompter to make one, saying so, plain where allowed" in {
      val bus = new QuietBus
      val service = new FakeSecretService(bus)
      try {
        service.asGnomeKeyring(prompter = false)
        service.hasCollection = false
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        SecureKeys.kind shouldBe SecureKeyKind.Unavailable
        SecureKeys.kindProblem.getOrElse("") should include("couldn't be unlocked or created in this session")
        val failed = fails(SecureKeys.seal("k", text(4, 16L)))
        failed should include("couldn't be unlocked or created in this session")
        failed should include("SecureKeys.allowPlain")
        failed should not include "dismissed"
        service.prompts shouldBe 0
        SecureKeys.allowPlain = true
        SecureKeys.kind shouldBe SecureKeyKind.Plain
        val p = text(32, 17L)
        val box = run(SecureKeys.seal("k", p))
        new File(SecureKeys.directory, "k" + PlainKeys.Suffix).isFile shouldBe true
        service.items shouldBe empty
        run(SecureKeys.open("k", box)).toSeq shouldBe p.toSeq
      } finally {
        service.stop()
        bus.stop()
      }
    }
    "fail a call whose prompt cannot be shown, saying so, and be Unavailable after, plain taking that call where allowed" in {
      val bus = new QuietBus
      val service = new FakeSecretService(bus)
      try {
        service.asGnomeKeyring(prompter = true)
        service.hasCollection = false
        service.promptFails = true
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        // a prompter is on the bus, so it may be able to make the keyring: kind cannot know without asking
        SecureKeys.kind shouldBe SecureKeyKind.Os
        SecureKeys.kindProblem shouldBe None
        val failed = fails(SecureKeys.seal("k", text(4, 18L)))
        failed should include("couldn't be unlocked or created in this session")
        failed should include("could not be shown")
        failed should not include "dismissed"
        SecureKeys.kind shouldBe SecureKeyKind.Unavailable
        SecureKeys.kindProblem.getOrElse("") should include("couldn't be unlocked or created in this session")
        fails(SecureKeys.seal("k", text(4, 18L))) should include("SecureKeys.allowPlain")
        // another process, plain keys allowed: the call that finds the prompt cannot be shown keeps its key plainly
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        SecureKeys.allowPlain = true
        SecureKeys.kind shouldBe SecureKeyKind.Os
        val p = text(40, 19L)
        val box = run(SecureKeys.seal("k2", p))
        SecureKeys.kind shouldBe SecureKeyKind.Plain
        new File(SecureKeys.directory, "k2" + PlainKeys.Suffix).isFile shouldBe true
        service.items shouldBe empty
        run(SecureKeys.open("k2", box)).toSeq shouldBe p.toSeq
      } finally {
        service.stop()
        bus.stop()
      }
    }
    "say the person dismissed GNOME Keyring's prompt where they did, failing only that call" in {
      val bus = new QuietBus
      val service = new FakeSecretService(bus)
      try {
        service.asGnomeKeyring(prompter = true)
        service.hasCollection = false
        service.dismiss = true
        // longer than GNOME Keyring takes to close a prompt it could not show
        service.answerAfter = 700L
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        SecureKeys.kind shouldBe SecureKeyKind.Os
        val failed = fails(SecureKeys.seal("k", text(4, 20L)))
        failed should include("The person dismissed the keyring's prompt to make a keyring")
        failed should not include "couldn't be unlocked"
        service.prompts shouldBe 1
        SecureKeys.kind shouldBe SecureKeyKind.Os
        SecureKeys.kindProblem shouldBe None
        service.dismiss = false
        service.answerAfter = 0L
        val p = text(24, 21L)
        val box = run(SecureKeys.seal("k", p))
        service.prompts shouldBe 2
        service.hasCollection shouldBe true
        service.items.size shouldBe 1
        run(SecureKeys.open("k", box)).toSeq shouldBe p.toSeq
      } finally {
        service.stop()
        bus.stop()
      }
    }
    "be Unavailable where none answers on the bus, every call refused" in {
      val bus = new QuietBus
      try {
        SecureKeys.holder = Some(new SecretServiceKeys(() => Some(bus.path)))
        SecureKeys.kind shouldBe SecureKeyKind.Unavailable
        fails(SecureKeys.seal("k", text(4, 15L))) should include("SecureKeys.allowPlain")
      } finally bus.stop()
    }
  }
}
