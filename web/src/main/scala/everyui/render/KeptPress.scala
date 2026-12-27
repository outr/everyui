package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** A notification's button pressed with no window of the app open: the service worker (`everyui.sbt.WebApp.worker`)
  * keeps what was pressed in the store a page and it both read (`PushMark`'s), under a random name, and opens the app
  * with that name alone in its address. What an address says of a press is so never believed: a link anyone wrote can
  * name only what the worker kept, which it cannot know, and which is read once. (0.1.126) */
private[render] object KeptPress {
  /** The address's parameter for a push's button, and for a notice's. */
  val push = "everyui-press"
  val notice = "everyui-notice-press"

  // what a worker of 0.1.125 or before put in the address: taken out of it, and not read
  private val told = Map(push -> List("everyui-action", "everyui-push", "everyui-text"), notice -> List("everyui-notice-action"))

  /** What the worker kept for the press the page was opened for by the parameter `name`, taken out of the address and of
    * the store; `heard` never where the address names none, or one the worker did not keep. */
  def take(name: String)(heard: js.Dynamic => Unit): Unit = {
    val search = dom.window.location.search
    if (search.contains("everyui-")) {
      val params = new dom.URLSearchParams(search)
      val key = Option(params.get(name)).getOrElse("")
      val old = told(name).filter(n => params.get(n) != null)
      if (key.nonEmpty || old.nonEmpty) {
        (name :: old).foreach(n => params.delete(n))
        val rest = params.toString
        dom.window.history.replaceState(dom.window.history.state, "",
          dom.window.location.pathname + (if (rest.isEmpty) "" else "?" + rest) + dom.window.location.hash)
      }
      if (old.nonEmpty) Platform.log("push: a button told in the address not heard: only the app's worker tells of one")
      if (key.nonEmpty) read(name + ":" + key)(kept => heard(kept))
    }
  }

  private def read(key: String)(got: js.Dynamic => Unit): Unit = PushMark.open {
    case None => ()
    case Some(db) => try {
      val change = db.transaction(PushMark.store, "readwrite")
      val asked = change.objectStore(PushMark.store).get(key)
      asked.onsuccess = (_: js.Any) => change.objectStore(PushMark.store).delete(key)
      // heard once it is gone from the store, so that no other page hears it too
      change.oncomplete = (_: js.Any) => {
        db.close()
        val kept = asked.result
        if (js.isUndefined(kept) || kept == null) Platform.log("push: no such press kept, none heard") else got(kept)
      }
      change.onabort = (_: js.Any) => db.close()
    }
    catch { case e: Throwable =>
      Platform.logError("push: a press not read", e)
      db.close()
    }
  }
}
