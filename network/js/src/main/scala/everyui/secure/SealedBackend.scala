package everyui.secure

import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.{ArrayBuffer, Int8Array, Uint8Array, byteArray2Int8Array, int8Array2ByteArray}

/** The browser's sealed records (`SealedStore`): IndexedDB, which answers later, keeps binary as it is and holds far more
  * than localStorage's few megabytes of plain strings. One database for the app's origin ("everyui-sealed") with one
  * object store ("records"), a record under "<store>/<id>" (neither has a '/', so a store's records are the keys from
  * "<store>/" to "<store>0"), its value the sealed bytes as a Uint8Array: sealed before they reach IndexedDB, which
  * never sees them plain. Each call is one transaction, a write's strictly durable where the browser offers the choice,
  * so a put is the old record or the new one and is complete once the browser says it is on the disk. */
object SealedBackend {
  private val database = "everyui-sealed"
  private val records = "records"

  // the database, opened the first time it is wanted (and again after a failed open)
  private var opened: Option[Task[js.Dynamic]] = None

  def write(store: String, id: String, box: Array[Byte]): Task[Unit] = {
    val bytes = byteArray2Int8Array(box)
    val value = new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.length)
    transact[Unit]("readwrite", _.put(value, store + "/" + id), _ => ())
  }

  def read(store: String, id: String): Task[Option[Array[Byte]]] =
    transact[Option[Array[Byte]]]("readonly", _.get(store + "/" + id), found =>
      if (js.isUndefined(found) || found == null) None
      else if (found.isInstanceOf[Uint8Array]) {
        val view = found.asInstanceOf[Uint8Array]
        Some(int8Array2ByteArray(new Int8Array(view.buffer, view.byteOffset, view.length)))
      } else if (found.isInstanceOf[ArrayBuffer]) Some(int8Array2ByteArray(new Int8Array(found.asInstanceOf[ArrayBuffer])))
      else throw new IllegalStateException("Not a sealed record: " + store + "/" + id))

  def delete(store: String, id: String): Task[Unit] =
    transact[Unit]("readwrite", _.delete(store + "/" + id), _ => ())

  def ids(store: String): Task[List[String]] =
    transact[List[String]]("readonly", _.getAllKeys(range(store)), found => {
      val keys = found.asInstanceOf[js.Array[js.Any]]
      val prefix = store + "/"
      keys.toList.map(k => k: Any).collect { case k: String if k.startsWith(prefix) => k.substring(prefix.length) }
        .filter(SealedStore.valid)
    })

  def clear(store: String): Task[Unit] =
    transact[Unit]("readwrite", _.delete(range(store)), _ => ())

  // every key of `store`: from "<store>/" up to, not including, "<store>0" ('0' comes just after '/')
  private def range(store: String): js.Dynamic =
    js.Dynamic.global.IDBKeyRange.bound(store + "/", store + "0", false, true)

  /** One transaction on the records: `ask` makes its request, and once the transaction is complete `answer` makes the
    * result of what the request found. */
  private def transact[T](mode: String, ask: js.Dynamic => js.Dynamic, answer: js.Any => T): Task[T] =
    db.flatMap { d =>
      val done = Task.completable[T]
      try {
        val tx =
          if (mode == "readwrite") d.transaction(records, mode, js.Dynamic.literal(durability = "strict"))
          else d.transaction(records, mode)
        val request = ask(tx.objectStore(records))
        val complete: js.Function1[js.Any, Unit] = _ =>
          try done.success(answer(request.result.asInstanceOf[js.Any]))
          catch { case t: Throwable => done.failure(t) }
        val aborted: js.Function1[js.Any, Unit] = _ => done.failure(failure("A sealed record's transaction failed", tx.error))
        tx.oncomplete = complete
        tx.onabort = aborted
      } catch { case t: Throwable => done.failure(t) }
      done
    }

  private def db: Task[js.Dynamic] = synchronized {
    opened match {
      case Some(task) => task
      case None =>
        val done = Task.completable[js.Dynamic]
        opened = Some(done)
        try {
          val factory = js.Dynamic.global.indexedDB
          if (js.isUndefined(factory) || factory == null) throw new IllegalStateException("This browser keeps no IndexedDB")
          val request = factory.open(database, 1)
          val upgrade: js.Function1[js.Any, Unit] = _ => {
            val made = request.result.asInstanceOf[js.Dynamic]
            if (!made.objectStoreNames.contains(records).asInstanceOf[Boolean]) made.createObjectStore(records)
          }
          val success: js.Function1[js.Any, Unit] = _ => {
            val made = request.result.asInstanceOf[js.Dynamic]
            // another tab moving the database on closes this one, to be opened again when it is next wanted
            val change: js.Function1[js.Any, Unit] = _ => {
              made.close()
              forget()
            }
            made.onversionchange = change
            done.success(made)
          }
          val error: js.Function1[js.Any, Unit] = _ => {
            forget()
            done.failure(failure("The sealed records' database did not open", request.error))
          }
          request.onupgradeneeded = upgrade
          request.onsuccess = success
          request.onerror = error
        } catch {
          case t: Throwable =>
            forget()
            done.failure(t)
        }
        done
    }
  }

  private def forget(): Unit = synchronized { opened = None }

  private def failure(what: String, error: js.Dynamic): Throwable = {
    val said = if (js.isUndefined(error) || error == null) "" else ": " + error.name.toString + " " + error.message.toString
    new IllegalStateException(what + said)
  }
}
