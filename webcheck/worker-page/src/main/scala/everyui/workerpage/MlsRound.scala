package everyui.workerpage

import everyui.worker.Worker
import rapid.Task

import scala.scalajs.js.typedarray.Uint8Array
import scala.util.{Failure, Success}

/** Voidcraft's real MLS library (voidcraft-mls over OpenMLS, suite 0x004F, its production web build) in the page's
  * "mls" worker, asked through `Worker.ask` as Voidcraft's `WebMls` asks it: two devices, Alice and Bob; Bob's key
  * package; Alice's group, Bob added and joined by its Welcome; a message each way, encrypted by one and decrypted by
  * the other, the plaintext and its sender back; and a message that is not one refused. The library's framing
  * (mls/src/lib.rs): arguments and items each `[u32 little-endian length][bytes]`, an answer `[0][items…]` or
  * `[1][utf-8 error]`. Says `checks` checks through `check`. */
object MlsRound {
  val checks: Int = 5

  private val DeviceNew = 1
  private val Free = 3
  private val KeyPackage = 4
  private val GroupCreate = 5
  private val Add = 6
  private val MergePending = 10
  private val Process = 12
  private val Join = 15
  private val Encrypt = 18
  private val Random = 34
  private val Info = 91

  // MLS_128_MLKEM768X25519_AES128GCM_SHA256_Ed25519, Voidcraft's suite, little-endian
  private val suite = Array[Byte](0x4f, 0x00)

  private def utf8(s: String): Array[Byte] = s.getBytes("UTF-8")

  private def text(b: Array[Byte]): String = new String(b, "UTF-8")

  private def le32(n: Int): Array[Byte] = Array(n, n >>> 8, n >>> 16, n >>> 24).map(_.toByte)

  private def framed(items: Seq[Array[Byte]]): Array[Byte] = items.flatMap(i => le32(i.length) ++ i).toArray

  private def unframed(b: Array[Byte]): List[Array[Byte]] = {
    var at = 0
    var out = List.empty[Array[Byte]]
    while (at < b.length) {
      if (at + 4 > b.length) throw new IllegalStateException("a truncated item length in the library's answer")
      val n = (b(at) & 0xff) | (b(at + 1) & 0xff) << 8 | (b(at + 2) & 0xff) << 16 | (b(at + 3) & 0xff) << 24
      at += 4
      if (n < 0 || n > b.length - at) throw new IllegalStateException("a truncated item in the library's answer")
      out :+= b.slice(at, at + n)
      at += n
    }
    out
  }

  private def toJs(b: Array[Byte]): Uint8Array = {
    val out = new Uint8Array(b.length)
    b.indices.foreach(i => out(i) = (b(i) & 0xff).toShort)
    out
  }

  private def fromJs(b: Uint8Array): Array[Byte] = (0 until b.length).map(i => b(i).toByte).toArray

  // One op: Right(its items), or Left(the library's error); an ask that fails fails the task
  private def call(worker: Worker, op: Int, args: Array[Byte]*): Task[Either[String, List[Array[Byte]]]] =
    worker.ask(op.toString, toJs(framed(args))).map { answer =>
      val b = fromJs(answer)
      if (b.isEmpty) Left("an empty answer")
      else if (b(0) == 0) Right(unframed(b.drop(1)))
      else Left(text(b.drop(1)))
    }

  // One op that must succeed
  private def ok(worker: Worker, op: Int, args: Array[Byte]*): Task[List[Array[Byte]]] = call(worker, op, args*).map {
    case Right(items) => items
    case Left(error) => throw new IllegalStateException(s"voidcraft-mls op $op failed: $error")
  }

  def run(check: (String, Boolean) => Unit): Task[Unit] = {
    val worker = Worker("mls")
    val gid = utf8("everyui-worker-check")
    val hello = "Hello Bob, from Alice, end to end"
    val reply = "And back to Alice, from Bob"
    val steps = for {
      info <- ok(worker, Info)
      said = info.headOption.map(text).getOrElse("")
      _ = check(s"mls: Voidcraft's library started in its worker and says what it is ($said)",
        said.contains("voidcraft-mls") && said.contains("openmls"))
      aliceKey <- ok(worker, Random, le32(32))
      bobKey <- ok(worker, Random, le32(32))
      alice <- ok(worker, DeviceNew, suite, utf8("alice"), aliceKey.head)
      bob <- ok(worker, DeviceNew, suite, utf8("bob"), bobKey.head)
      kp <- ok(worker, KeyPackage, bob.head)
      _ <- ok(worker, GroupCreate, alice.head, gid)
      added <- ok(worker, Add, alice.head, gid, kp.head)
      _ <- ok(worker, MergePending, alice.head, gid)
      joined <- ok(worker, Join, bob.head, added(1))
      _ = check("mls: Alice made a group and added Bob, who joined it by its Welcome",
        aliceKey.head.length == 32 && joined.headOption.exists(_.sameElements(gid)))
      sealed1 <- ok(worker, Encrypt, alice.head, gid, utf8(hello))
      opened1 <- ok(worker, Process, bob.head, gid, sealed1.head)
      _ = check(s"mls: Alice's message, encrypted in the worker, decrypted by Bob: its plaintext and sender back " +
        s"(${sealed1.head.length} bytes sealed)",
        !sealed1.head.containsSlice(utf8(hello)) && opened1.headOption.exists(_.sameElements(Array[Byte](0))) &&
          opened1.lift(1).map(text).contains(hello) && opened1.lift(2).map(text).contains("alice"))
      sealed2 <- ok(worker, Encrypt, bob.head, gid, utf8(reply))
      opened2 <- ok(worker, Process, alice.head, gid, sealed2.head)
      _ = check("mls: Bob's reply decrypted by Alice: its plaintext and sender back",
        opened2.headOption.exists(_.sameElements(Array[Byte](0))) && opened2.lift(1).map(text).contains(reply) &&
          opened2.lift(2).map(text).contains("bob"))
      garbage <- call(worker, Process, bob.head, gid, utf8("not a message"))
      _ = check("mls: a message that is not one refused by the library, and the ask still answered", garbage.isLeft)
      _ <- ok(worker, Free, alice.head)
      _ <- ok(worker, Free, bob.head)
    } yield ()
    steps.attempt.map {
      case Failure(e) => check(s"mls: the round trip through Voidcraft's library threw ${e.getMessage}", false)
      case Success(_) => ()
    }.map(_ => worker.close())
  }
}
