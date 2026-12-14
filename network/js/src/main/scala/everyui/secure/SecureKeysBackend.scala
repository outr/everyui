package everyui.secure

import rapid.Task

import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** The web's keys: a non-extractable AES-GCM CryptoKey a name (`crypto.subtle.generateKey`, 256 bits, `extractable`
  * false, so no script on the page can read the key's bytes), kept by structured clone in an IndexedDB database of
  * EveryUI's own (`everyui-secure-keys`, one object store `keys` keyed by the name), never localStorage, which holds
  * only strings and so only an extractable key. A key is loaded once a page and kept here after; the first key is added
  * with `add`, so two tabs making one at once keep the first and both use it. The page asks once for persistent storage
  * (`navigator.storage.persist()`, best effort), so the browser does not evict the database under pressure. Kind
  * Browser; Unavailable where the page has no `crypto.subtle` (an insecure origin) or no IndexedDB.
  *
  * The subtle API and IndexedDB are reached through js.Dynamic: their promises and requests are chained here as the
  * browser has them, which scalajs-dom 2.8's facades type no more closely. */
object SecureKeysBackend {
  private val Database = "everyui-secure-keys"
  private val Keys = "keys"

  private def global: js.Dynamic = js.Dynamic.global.globalThis
  private def defined(v: js.Dynamic): Boolean = !js.isUndefined(v) && v != null

  private def subtle: js.Dynamic = {
    val crypto = global.selectDynamic("crypto")
    if (defined(crypto)) crypto.selectDynamic("subtle") else crypto
  }

  def kind: SecureKeyKind =
    if (defined(subtle) && defined(global.selectDynamic("indexedDB"))) SecureKeyKind.Browser else SecureKeyKind.Unavailable

  def kindNow: Task[SecureKeyKind] = Task.pure(kind)

  def kindProblem: Option[String] =
    if (kind == SecureKeyKind.Unavailable) Some("no crypto.subtle or IndexedDB on this page") else None

  // each name's key, as a promise of it (shared by the calls that ask while it loads)
  private var keys: Map[String, js.Dynamic] = Map.empty
  private var database: js.Dynamic = null
  private var persistAsked = false

  def seal(name: String, plaintext: Array[Byte]): Task[Array[Byte]] = Task.defer {
    if (kind == SecureKeyKind.Unavailable) Task.error(SecureKeys.refused("no crypto.subtle or IndexedDB on this page"))
    else {
      val nonce = new Uint8Array(12)
      global.crypto.getRandomValues(nonce)
      val encrypted = after(keyFor(name, create = true)) { key =>
        subtle.encrypt(js.Dynamic.literal(name = "AES-GCM", iv = nonce, tagLength = 128), key, plaintext.toTypedArray)
      }
      task(encrypted, name, "seal").map { buffer =>
        val ct = new Int8Array(buffer.asInstanceOf[ArrayBuffer]).toArray
        val out = new Array[Byte](12 + ct.length)
        var i = 0
        while (i < 12) {
          out(i) = nonce(i).toByte
          i += 1
        }
        System.arraycopy(ct, 0, out, 12, ct.length)
        out
      }
    }
  }

  def open(name: String, box: Array[Byte]): Task[Array[Byte]] = Task.defer {
    if (kind == SecureKeyKind.Unavailable) Task.error(SecureKeys.refused("no crypto.subtle or IndexedDB on this page"))
    else if (box.length < 28)
      Task.error(new SecureKeyException("Not sealed bytes: " + box.length + " bytes is shorter than a nonce and a tag"))
    else {
      val typed = box.toTypedArray
      val opened = after(keyFor(name, create = false)) { key =>
        subtle.decrypt(js.Dynamic.literal(name = "AES-GCM", iv = typed.subarray(0, 12), tagLength = 128), key,
          typed.subarray(12, typed.length))
      }
      task(opened, name, "open").map(buffer => new Int8Array(buffer.asInstanceOf[ArrayBuffer]).toArray)
    }
  }

  def forget(name: String): Task[Unit] = Task.defer {
    if (kind == SecureKeyKind.Unavailable) Task.error(SecureKeys.refused("no crypto.subtle or IndexedDB on this page"))
    else {
      keys = keys - name
      task(after(db()) { d =>
        val tx = d.transaction(Keys, "readwrite")
        tx.objectStore(Keys).delete(name)
        done(tx)
      }, name, "forget").map(_ => ())
    }
  }

  // `f` on what `p` resolves to (a promise `f` answers is waited for)
  private def after(p: js.Dynamic)(f: js.Dynamic => js.Any): js.Dynamic = {
    val next: js.Function1[js.Dynamic, js.Any] = v => f(v)
    p.applyDynamic("then")(next)
  }

  // a promise of what `start` hands its resolve, or of the failure it hands its reject
  private def promise(start: (js.Function1[js.Any, Unit], js.Function1[js.Any, Unit]) => Unit): js.Dynamic = {
    val executor: js.Function2[js.Function1[js.Any, Unit], js.Function1[js.Any, Unit], Unit] =
      (resolve, reject) => start(resolve, reject)
    js.Dynamic.newInstance(global.Promise)(executor)
  }

  // an IndexedDB request's result
  private def requested(r: js.Dynamic): js.Dynamic = promise { (resolve, reject) =>
    val ok: js.Function1[js.Any, Unit] = _ => resolve(r.result.asInstanceOf[js.Any])
    val bad: js.Function1[js.Any, Unit] = _ => reject(r.error.asInstanceOf[js.Any])
    r.updateDynamic("onsuccess")(ok)
    r.updateDynamic("onerror")(bad)
  }

  // a transaction's end
  private def done(tx: js.Dynamic): js.Dynamic = promise { (resolve, reject) =>
    val ok: js.Function1[js.Any, Unit] = _ => resolve(true)
    val bad: js.Function1[js.Any, Unit] = _ => reject(tx.error.asInstanceOf[js.Any])
    tx.updateDynamic("oncomplete")(ok)
    tx.updateDynamic("onerror")(bad)
    tx.updateDynamic("onabort")(bad)
  }

  // the database, opened (and its store made) once a page
  private def db(): js.Dynamic = {
    if (database == null) {
      if (!persistAsked) {
        persistAsked = true
        // best effort: a browser that will not, or has no such thing, keeps the database as any other site's
        try {
          val storage = global.navigator.selectDynamic("storage")
          if (defined(storage) && js.typeOf(storage.selectDynamic("persist")) == "function") {
            val ignored: js.Function1[js.Any, Unit] = _ => ()
            storage.persist().applyDynamic("then")(ignored, ignored)
          }
        } catch { case _: Throwable => () }
      }
      val request = global.indexedDB.open(Database, 1)
      val upgrade: js.Function1[js.Any, Unit] = _ => {
        val d = request.result
        if (!d.objectStoreNames.contains(Keys).asInstanceOf[Boolean]) d.createObjectStore(Keys)
      }
      request.updateDynamic("onupgradeneeded")(upgrade)
      database = requested(request)
      val forgotten: js.Function1[js.Any, js.Any] = e => {
        database = null
        js.Dynamic.global.Promise.reject(e)
      }
      database = database.applyDynamic("catch")(forgotten)
    }
    database
  }

  // the key `name`, loaded, or made where `create` and there is none
  private def keyFor(name: String, create: Boolean): js.Dynamic = keys.getOrElse(name, {
    val loaded = after(db()) { d =>
      requested(d.transaction(Keys, "readonly").objectStore(Keys).get(name))
    }
    val key = after(loaded) { found =>
      if (!js.isUndefined(found) && found != null) found
      else if (!create) js.Dynamic.global.Promise.reject(new SecureKeyException("There is no key " + name +
        " (Browser): nothing sealed under it can be opened").asInstanceOf[js.Any])
      else after(subtle.generateKey(js.Dynamic.literal(name = "AES-GCM", length = 256), false,
        js.Array("encrypt", "decrypt"))) { made =>
        after(db()) { d =>
          val tx = d.transaction(Keys, "readwrite")
          tx.objectStore(Keys).add(made, name)
          val kept: js.Function1[js.Any, js.Any] = _ => made
          // another tab made it first: its key is the one
          val taken: js.Function1[js.Any, js.Any] = _ =>
            requested(db().transaction(Keys, "readonly").objectStore(Keys).get(name))
          done(tx).applyDynamic("then")(kept, taken)
        }
      }
    }
    // a failure is not kept: the next call asks again
    val dropped: js.Function1[js.Any, js.Any] = e => {
      keys = keys - name
      js.Dynamic.global.Promise.reject(e)
    }
    val held = key.applyDynamic("catch")(dropped)
    keys = keys + (name -> held)
    held
  })

  // the promise's value as a task; a failure the browser gives (a wrong tag: OperationError) said as SecureKeys says it
  private def task(p: js.Dynamic, name: String, what: String): Task[js.Any] = {
    val result = Task.completable[js.Any]
    val ok: js.Function1[js.Any, Unit] = v => {
      result.success(v)
      ()
    }
    val bad: js.Function1[js.Any, Unit] = e => {
      val failure: Throwable = e match {
        case t: Throwable => t
        case _ =>
          val errorName = try String.valueOf(e.asInstanceOf[js.Dynamic].name) catch { case _: Throwable => "" }
          if (what == "open" && errorName == "OperationError")
            new SecureKeyException("The bytes do not open under the key " + name +
              ": sealed under another key, changed, or cut short")
          else new SecureKeyException("The browser refused to " + what + " with the key " + name + ": " + String.valueOf(e))
      }
      result.failure(failure)
      ()
    }
    p.applyDynamic("then")(ok, bad)
    result
  }
}
