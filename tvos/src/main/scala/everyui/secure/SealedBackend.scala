package everyui.secure

import everyui.tvos.{uiSealedClear, uiSealedDelete, uiSealedGet, uiSealedIds, uiSealedPut}
import rapid.Task

/** An Apple device's sealed records (`SealedStore`; swift/runtime/SealRuntime.swift): a file a record,
  * `<SealedStore.directory>/<store>/<id>`, holding only the sealed bytes, written to a temporary file beside it, synced,
  * and renamed over the old one. While `directory` is "" an iPhone and an iPad keep them in the app's Application
  * Support, out of its backups (`everyui-sealed`). An Apple TV gives an app nowhere to keep files but its Caches, which it empties
  * when it wants the room and the app is not running: there a record of 8 KB or less goes in the app's defaults instead,
  * which it leaves alone, while all of those come to 128 KB at most. */
object SealedBackend {
  def write(store: String, id: String, box: Array[Byte]): Task[Unit] =
    told(done => uiSealedPut(SealedStore.directory, store, id, box, done))

  def read(store: String, id: String): Task[Option[Array[Byte]]] = Task.defer {
    val done = Task.completable[Option[Array[Byte]]]
    uiSealedGet(SealedStore.directory, store, id, (why, found, box) => {
      if (why.nonEmpty) done.failure(new RuntimeException(why))
      else if (found) done.success(Some(box))
      else done.success(None)
    })
    done
  }

  def delete(store: String, id: String): Task[Unit] =
    told(done => uiSealedDelete(SealedStore.directory, store, id, done))

  def ids(store: String): Task[List[String]] = Task.defer {
    val done = Task.completable[List[String]]
    uiSealedIds(SealedStore.directory, store, (why, ids) => {
      if (why.nonEmpty) done.failure(new RuntimeException(why))
      else done.success(ids.filter(id => SealedStore.valid(id)))
    })
    done
  }

  def clear(store: String): Task[Unit] = told(done => uiSealedClear(SealedStore.directory, store, done))

  // what `ask` tells once it is done: why it failed, or ""
  private def told(ask: (String => Unit) => Unit): Task[Unit] = Task.defer {
    val done = Task.completable[Unit]
    ask(why => {
      if (why.nonEmpty) done.failure(new RuntimeException(why))
      else done.success(())
    })
    done
  }
}
