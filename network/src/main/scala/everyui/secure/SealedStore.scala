package everyui.secure

import rapid.Task

/** Records the device keeps only sealed: what an end-to-end encrypted conversation needs on hand between launches (its
  * decrypted copy, each device's group state), which must never lie on the disk as it reads. Each record is sealed under
  * the key `key` names (`SecureKeys.seal`) before it is written and opened as it is read, so what the platform keeps is
  * the sealed bytes and nothing else; a record that does not open (another key, or bytes changed on the disk) fails its
  * `get` rather than coming back empty, so the app can tell a record it lost from one it never had.
  *
  * Where it lives: on Android, the JVM desktop and Qt a file a record under `<the app's data>/sealed/<name>/`
  * (`SealedStore.directory`), written to a temporary file beside it, synced, and renamed over the old one; in a browser
  * IndexedDB, one database ("everyui-sealed") with one put a transaction (localStorage is no place for it: synchronous,
  * a few megabytes, strings, and plain); on an iPhone and an iPad a file a record in the app's Application Support, kept
  * out of its backups. A Roku keeps none: every call fails there.
  *
  * An Apple TV promises an app no place on its disk: only Caches, which the system may empty while the app is not
  * running. A record of 8 KB or less, sealed, is kept in the app's defaults there, which it leaves alone, while those of
  * every store come to 128 KB at most; anything more is a file in Caches, whole while it is there, but a `get` may find
  * None where a `put` had completed. Keep there what the server can give again.
  *
  * Atomic a record: a write cut short (the app killed, the power gone) leaves the record as it was or as it was being
  * made, never part of each. Ordered: every call on a store takes its turn as it is called, before its task is run, and
  * runs once the one called before it has finished, so a record written is on the disk before anything asked after it
  * begins (a commit's new state before the next message's), and a `get` reads what the `put`s called before it wrote.
  * The task a `put` returns completes once its record is durable, and fails where it could not be written; the write is
  * made whether or not that task is run. The order is one process's: a store is kept by one process at a time.
  *
  * The ids are written as they are (the files' names, the database's keys), so they must be opaque: a conversation's
  * id from the server, never its title or who is in it. They are made of letters, digits, '.', '-' and '_', at most
  * 128 of them and not starting with '.' (`SealedStore.valid`); anything else fails the call. A disk that does not tell
  * case apart (a Mac's, Windows') keeps two ids differing only in case as one record: keep to one case. The id and the store's
  * name are sealed with the record and checked as it is opened, so a sealed record moved to another id does not open
  * as that one. A keyed hash of the id would hide even that much, but needs a key the sealing does not offer and would
  * cost `ids` an index of its own; an opaque id says nothing to hide.
  *
  * This is the seam a sealed collection in a LightDB module would use (a collection option `sealedWith = Some(keyName)`
  * putting each document through `put`, `get` and `delete` here); there is no such module yet.
  *
  * `seal` and `open` are `SecureKeys`' (`SealedStore(name, key)`); a spec passes its own. */
final class SealedStore(val name: String, val key: String,
                        seal: (String, Array[Byte]) => Task[Array[Byte]],
                        open: (String, Array[Byte]) => Task[Array[Byte]]) {
  /** Seal `bytes` and keep them under `id`, in place of whatever was there; complete once they are durable. */
  def put(id: String, bytes: Array[Byte]): Task[Unit] = checked(id) {
    // framed (and so copied) now: the bytes as they are when `put` is called, whatever the caller does with them after
    val plain = SealedStore.framed(name, id, bytes)
    SealedStore.queued(name, () => seal(key, plain).flatMap(box => SealedBackend.write(name, id, box)))
  }

  /** The record under `id`, opened, or None where there is none; fails where it is there but does not open. */
  def get(id: String): Task[Option[Array[Byte]]] = checked(id) {
    SealedStore.queued(name, () => SealedBackend.read(name, id).flatMap[Option[Array[Byte]]] {
      case None => Task.pure[Option[Array[Byte]]](None)
      case Some(box) => open(key, box).map(plain => Some(SealedStore.unframed(name, id, plain)))
    })
  }

  /** Forget the record under `id`. Forgetting one that is not there is not an error. */
  def delete(id: String): Task[Unit] = checked(id) {
    SealedStore.queued(name, () => SealedBackend.delete(name, id))
  }

  /** The ids the store holds, in no particular order. */
  def ids: Task[List[String]] = named {
    SealedStore.queued(name, () => SealedBackend.ids(name))
  }

  /** Forget every record in the store (the key it was sealed with is `SecureKeys.forget`'s to forget). */
  def clear(): Task[Unit] = named {
    SealedStore.queued(name, () => SealedBackend.clear(name))
  }

  // a bad name or id fails the task rather than throwing from the call
  private def named[T](task: => Task[T]): Task[T] =
    if (SealedStore.valid(name)) task
    else Task.error(new IllegalArgumentException("Not a sealed store's name: " + name))

  private def checked[T](id: String)(task: => Task[T]): Task[T] =
    if (SealedStore.valid(id)) named(task)
    else Task.error(new IllegalArgumentException("Not an opaque id: " + id))
}

object SealedStore {
  /** Where the stores are kept on a platform of files, a directory each: `<the app's data>/sealed`. The desktop's
    * backends set it as they start (JavaFX's `~/.<app>/sealed`, Qt's `$XDG_DATA_HOME/<app>/sealed`) where the app has
    * not; Android's is the app's own files kept out of its backups (`noBackupFilesDir/sealed`) while it is "", and an
    * Apple device's as said above, one named here being taken as it is, for files alone. An app may set it before its
    * first store is used; a spec sets it to a directory of its own. */
  var directory: String = ""

  /** The store `name`, its records sealed under the key `key` names. */
  def apply(name: String, key: String): SealedStore =
    new SealedStore(name, key, (k, bytes) => SecureKeys.seal(k, bytes), (k, box) => SecureKeys.open(k, box))

  /** Whether `word` may be a store's name or a record's id: 1 to 128 letters, digits, '.', '-' and '_', not starting
    * with '.' (where a platform of files keeps its temporary files). */
  def valid(word: String): Boolean =
    word.nonEmpty && word.length <= 128 && word.charAt(0) != '.' && word.forall(c =>
      (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_')

  // each store's last turn taken, by name, so two SealedStores of one name still keep one order
  private var turns: Map[String, Task[Unit]] = Map.empty

  /** `op` once every call taken on the store `name` before it has finished, its result handed back; begun now, so
    * the order is the order of the calls, whether or not the task returned is ever run. */
  private[secure] def queued[T](name: String, op: () => Task[T]): Task[T] = {
    val done = Task.completable[T]
    val turn = Task.completable[Unit]
    val before = synchronized {
      val previous = turns.getOrElse(name, Task.unit)
      turns = turns.updated(name, turn)
      previous
    }
    before.flatMap(_ => try op() catch { case t: Throwable => Task.error[T](t) }).attempt.map { result =>
      // the next call goes on whether this one worked or not
      turn.success(())
      result match {
        case scala.util.Success(value) => done.success(value)
        case scala.util.Failure(failure) => done.failure(failure)
      }
    }.startUnit()
    done
  }

  // What is sealed: a version, the length of what the record is ("<name>/<id>"), that, and the bytes. The name and the
  // id are only the characters `valid` allows, so a character is a byte.
  private[secure] def framed(name: String, id: String, bytes: Array[Byte]): Array[Byte] = {
    val label = name + "/" + id
    val out = new Array[Byte](3 + label.length + bytes.length)
    out(0) = 1
    out(1) = ((label.length >> 8) & 0xff).toByte
    out(2) = (label.length & 0xff).toByte
    var i = 0
    while (i < label.length) {
      out(3 + i) = label.charAt(i).toByte
      i += 1
    }
    val from = 3 + label.length
    var j = 0
    while (j < bytes.length) {
      out(from + j) = bytes(j)
      j += 1
    }
    out
  }

  /** The bytes `framed` sealed for `id` in `name`; throws where what opened was made for another record. */
  private[secure] def unframed(name: String, id: String, plain: Array[Byte]): Array[Byte] = {
    val label = name + "/" + id
    if (plain.length < 3 || plain(0) != 1) throw new IllegalStateException("Not a sealed record: " + label)
    val length = ((plain(1) & 0xff) << 8) | (plain(2) & 0xff)
    if (length != label.length || plain.length < 3 + length)
      throw new IllegalStateException("A sealed record of another id, under " + label)
    var i = 0
    while (i < length) {
      if (plain(3 + i) != label.charAt(i).toByte)
        throw new IllegalStateException("A sealed record of another id, under " + label)
      i += 1
    }
    val from = 3 + length
    val out = new Array[Byte](plain.length - from)
    var j = 0
    while (j < out.length) {
      out(j) = plain(from + j)
      j += 1
    }
    out
  }
}
