package everyui.app

import everyui.render.Platform
import everyui.secure.{SealedStore, SecureKeys}
import rapid.Task

/** What an Apple device keeps sealed (`SealedStore`, `SecureKeys`), each step logged as `sealed: <step> ok` or `failed`:
  * a small record and a large one written and read back, one that does not open under another key, one deleted, and one
  * left for the next launch, which logs `sealed: kept ok` as it finds it. */
object SealedDemo {
  private val key = "demo-key"

  def run(): Unit = {
    val store = SealedStore("demo", key)
    Platform.log("sealed: kind " + SecureKeys.kind.toString + SecureKeys.kindProblem.map(w => " (" + w + ")").getOrElse(""))
    // (the first launch finds none)
    step("kept", () => store.get("kept").map(b => found(b, bytes(40, 7))))
      // a small one and a large one are kept in different places on an Apple TV
      .flatMap(_ => step("small", () => store.put("small", bytes(100, 1)).flatMap(_ => store.get("small"))
        .map(b => found(b, bytes(100, 1)))))
      .flatMap(_ => step("large", () => store.put("large", bytes(70000, 3)).flatMap(_ => store.get("large"))
        .map(b => found(b, bytes(70000, 3)))))
      .flatMap(_ => step("ids", () => store.ids.map(ids => ids.contains("small") && ids.contains("large"))))
      .flatMap(_ => step("none", () => store.get("never").map(b => b.isEmpty)))
      .flatMap(_ => step("deleted", () => store.delete("small").flatMap(_ => store.get("small")).map(b => b.isEmpty)))
      // the same records under a key of another name do not open
      .flatMap(_ => step("other key", () => SecureKeys.seal("demo-other", bytes(1, 1))
        .flatMap(_ => refused(SealedStore("demo", "demo-other").get("large")))))
      .flatMap(_ => step("written", () => store.put("kept", bytes(40, 7)).map(_ => true)))
      .start()
  }

  // `task` run and what came of it logged, the next going on whichever it was
  private def step(name: String, task: () => Task[Boolean]): Task[Unit] = task().map { good =>
    Platform.log("sealed: " + name + (if (good) " ok" else " failed"))
  }.handleError { t =>
    Platform.log("sealed: " + name + " failed: " + t.getMessage)
    Task.unit
  }

  private def refused(record: Task[Option[Array[Byte]]]): Task[Boolean] =
    record.map(_ => false).handleError(_ => Task.pure(true))

  private def found(record: Option[Array[Byte]], wanted: Array[Byte]): Boolean = record match {
    case Some(b) => same(b, wanted)
    case None => false
  }

  private def bytes(count: Int, step: Int): Array[Byte] = {
    val all = new Array[Byte](count)
    var i = 0
    while (i < count) {
      all(i) = ((i * step + step) & 0xff).toByte
      i += 1
    }
    all
  }

  private def same(a: Array[Byte], b: Array[Byte]): Boolean = {
    var good = a.length == b.length
    var i = 0
    while (good && i < a.length) {
      good = a(i) == b(i)
      i += 1
    }
    good
  }
}
