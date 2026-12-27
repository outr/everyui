package everyui.render

import everyui.push.PushMessage
import org.scalajs.dom

import scala.scalajs.js

/** The mark of who is signed in here (`Push.onlyFor`), kept in IndexedDB, the one store a page and its service worker
  * both read: database "everyui-push", store "kept", key "onlyFor", as the worker (`everyui.sbt.WebApp.worker`) reads
  * it for each push that names who it is for. None where nothing is kept or it cannot be read, so such a push is then
  * dropped. (0.1.107) */
private[render] object PushMark {
  val store = "kept"

  /** `mark` kept, "" forgetting it, and `done` once the browser has it on disk (`durability: "strict"`, where it knows
    * that), with whether it was written. */
  def keep(mark: String, done: Boolean => Unit): Unit = open {
    case None => done(false)
    case Some(db) =>
      val written = (is: Boolean) => {
        db.close()
        done(is)
      }
      try {
        val change = db.transaction(store, "readwrite", js.Dynamic.literal(durability = "strict"))
        change.oncomplete = (_: js.Any) => written(true)
        change.onabort = (_: js.Any) => written(false)
        val kept = change.objectStore(store)
        if (mark.isEmpty) kept.delete(PushMessage.onlyForKey) else kept.put(mark, PushMessage.onlyForKey)
      }
      catch { case e: Throwable =>
        Platform.logError("push: the mark not kept", e)
        written(false)
      }
  }

  /** `then` where a push that names `mark` is for who is signed in here now (`PushMessage.isFor`), at once where it
    * names no one; the push dropped otherwise, as where the mark changed on its way from the worker. */
  def wanted(mark: String)(then_ : () => Unit): Unit =
    if (mark.isEmpty) then_()
    else read { kept =>
      if (PushMessage.isFor(mark, kept)) then_() else Platform.log("push: one for someone not signed in here dropped")
    }

  private def read(got: String => Unit): Unit = open {
    case None => got("")
    case Some(db) =>
      val answer = (mark: String) => {
        db.close()
        got(mark)
      }
      try {
        val asked = db.transaction(store).objectStore(store).get(PushMessage.onlyForKey)
        asked.onsuccess = (_: js.Any) => answer((asked.result: Any) match {
          case s: String => s
          case _ => ""
        })
        asked.onerror = (_: js.Any) => answer("")
      }
      catch { case _: Throwable => answer("") }
  }

  /** The store opened, made where it is not there yet; None where the browser has none. */
  def open(got: Option[js.Dynamic] => Unit): Unit = try {
    val asked = dom.window.asInstanceOf[js.Dynamic].indexedDB.open("everyui-push", 1)
    asked.onupgradeneeded = (_: js.Any) => asked.result.createObjectStore(store)
    asked.onsuccess = (_: js.Any) => got(Some(asked.result))
    asked.onerror = (_: js.Any) => got(None)
  }
  catch { case e: Throwable =>
    Platform.logError("push: the mark's store not opened", e)
    got(None)
  }
}
