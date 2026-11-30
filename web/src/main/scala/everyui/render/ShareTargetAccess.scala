package everyui.render

import everyui.file.PickedFile
import everyui.share.SharedContent
import org.scalajs.dom

import scala.scalajs.js

/** What the app was shared (`everyui.share.ShareTarget`), as an installed web app with a share target in its manifest
  * (`everyui.sbt.WebShareTarget`) was opened for it. A POST share was kept by the page's service worker
  * (`everyui.sbt.WebApp.worker`), in its "everyui-shared" cache under the token the page's address names
  * (`everyui-share`): its words as JSON, `{title, text, url, files: [{name, type, size}]}`, and each file after it
  * (`<token>/<n>`). A GET share is in the address itself, under the names the manifest's share_target gives, read from
  * the manifest the page links, the page being at the target's action. Either is read once: the address loses what
  * named it, and the worker's cache what it kept. */
object ShareTargetAccess {
  private val token = "everyui-share"

  def received(done: Option[SharedContent] => Unit): Unit = {
    var answered = false
    val once: Option[SharedContent] => Unit = shared => if (!answered) {
      answered = true
      done(shared)
    }
    val params = new dom.URLSearchParams(dom.window.location.search)
    val named = Option(params.get(token)).getOrElse("")
    try {
      if (named.nonEmpty) kept(named, once)
      else if (dom.window.location.search.length > 1) asked(params, once)
      else once(None)
    } catch { case _: Throwable => once(None) }
  }

  // a POST share, as the worker kept it: read, let go, and taken out of the address
  private def kept(named: String, done: Option[SharedContent] => Unit): Unit = {
    forget(Seq(token))
    val caches = dom.window.asInstanceOf[js.Dynamic].caches
    if (js.isUndefined(caches) || caches == null) done(None)
    else {
      val at = dom.window.location.origin + "/.everyui-share/" + named
      failing(on(caches.open("everyui-shared")) { cache =>
        on(cache.`match`(at)) { answer =>
          if (js.isUndefined(answer) || answer == null) done(None)
          else on(answer.json()) { words =>
            val listed =
              if (js.Array.isArray(words.files)) words.files.asInstanceOf[js.Array[js.Dynamic]] else js.Array[js.Dynamic]()
            val reads = listed.toList.zipWithIndex.map { (f, n) =>
              on(cache.`match`(at + "/" + n.toString)) { file =>
                if (js.isUndefined(file) || file == null) null
                else on(file.blob()) { blob =>
                  js.Dynamic.newInstance(js.Dynamic.global.File)(js.Array(blob), text(f.name).getOrElse("shared"),
                    js.Dynamic.literal(`type` = text(f.`type`).getOrElse(String.valueOf(blob.`type`))))
                }
              }
            }
            on(js.Dynamic.global.Promise.all(js.Array(reads*))) { files =>
              val picked = files.asInstanceOf[js.Array[js.Any]].toList.collect {
                case f if f != null && !js.isUndefined(f) => FileAccess.picked(f.asInstanceOf[dom.File])
              }
              val gone = (at :: listed.indices.toList.map(n => at + "/" + n.toString)).map(k => cache.delete(k))
              on(js.Dynamic.global.Promise.all(js.Array(gone*))) { _ =>
                done(Some(SharedContent(text(words.title), text(words.text), text(words.url), picked)))
              }
            }
          }
        }
      }, done)
    }
  }

  // a GET share: the page at the manifest's share target's action, the words under its params' names in the address
  private def asked(params: dom.URLSearchParams, done: Option[SharedContent] => Unit): Unit = {
    val link = dom.document.querySelector("link[rel=manifest]")
    if (link == null) done(None)
    else {
      val manifest = link.asInstanceOf[dom.html.Link].href
      failing(on(dom.fetch(manifest).asInstanceOf[js.Dynamic]) { answer =>
        on(answer.json()) { json =>
          val target = json.share_target
          if (js.isUndefined(target) || target == null || js.typeOf(target) != "object" ||
            text(target.method).getOrElse("GET").toUpperCase != "GET") done(None)
          else {
            val action = new dom.URL(text(target.action).getOrElse("."), manifest)
            val names = if (js.isUndefined(target.params) || target.params == null) js.Dynamic.literal() else target.params
            val words = List(names.title, names.text, names.url).map(n => text(n))
            val values = words.map(_.flatMap(n => Option(params.get(n)).filter(_.nonEmpty)))
            if (action.origin != dom.window.location.origin || action.pathname != dom.window.location.pathname ||
              values.forall(_.isEmpty)) done(None)
            else {
              forget(words.flatten)
              done(Some(SharedContent(values(0), values(1), values(2), Nil)))
            }
          }
        }
      }, done)
    }
  }

  // a value the share gave as words, None for none
  private def text(v: js.Dynamic): Option[String] =
    if (js.isUndefined(v) || v == null || js.typeOf(v) != "string") None
    else Option(v.asInstanceOf[String]).filter(_.nonEmpty)

  private def on(promise: js.Dynamic)(f: js.Dynamic => Any): js.Dynamic =
    promise.`then`((v: js.Dynamic) => f(v).asInstanceOf[js.Any])

  private def failing(promise: js.Dynamic, done: Option[SharedContent] => Unit): Unit =
    promise.`catch`((_: js.Any) => done(None))

  // names taken out of the page's address, the rest of it kept
  private def forget(names: Seq[String]): Unit = {
    val params = new dom.URLSearchParams(dom.window.location.search)
    names.foreach(params.delete)
    val rest = params.toString
    dom.window.history.replaceState(dom.window.history.state, "",
      dom.window.location.pathname + (if (rest.isEmpty) "" else "?" + rest) + dom.window.location.hash)
  }
}
