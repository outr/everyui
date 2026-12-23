package everyui.render

import everyui.Permission
import everyui.push.{NoticeImage, NoticeVisibility, Push, PushAction, PushAnswer, PushButton, PushChannel,
  PushConversation, PushFormat, PushMessage, PushToken}
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** Push notifications (`everyui.push.Push`) through the Push API and the page's service worker, the one
  * `everyui.sbt.WebApp.write` installs (sw.js), which shows a notification that arrives while no window of the app is
  * in sight, opens or focuses the app at its path when it is tapped, and otherwise hands the message to the page. What
  * it hands over comes to the page as a message: `{everyui: "push", message}` (arrived while open), `{everyui: "open",
  * message}` (tapped), `{everyui: "act", id, message}` (a button chosen), `{everyui: "data", data}` (a data push, to
  * `Push.data`, in sight or not), `{everyui: "subscription", subscription}` (renewed by the browser). A button chosen
  * with no window of the app open opens it with `everyui-action` and `everyui-push` in its address, which `listen`
  * reads, hands to `Push.acted` and takes out of the address. `{everyui: "handled", id, message, text}` is a reply or a
  * background button the worker's push module handled (`WebPushModule`, 0.1.98), to `Push.handled`. A push that names
  * who it is for is compared by the worker, and again here as it comes to the app, with the mark `PushMark` keeps. */
object PushAccess {
  private def window: js.Dynamic = dom.window.asInstanceOf[js.Dynamic]
  private def workers: js.Dynamic = dom.window.navigator.asInstanceOf[js.Dynamic].serviceWorker

  def supported(): Boolean = window.isSecureContext.asInstanceOf[Boolean] && !js.isUndefined(workers) &&
    js.typeOf(window.PushManager) == "function" && js.typeOf(window.Notification) == "function"

  /** What the service worker hands the page, heard from the first use of `Push`, and a button the page was opened
    * for, heard on the next turn, once the app's `main` listens. */
  def listen(): Unit = if (supported()) {
    started()
    workers.addEventListener("message", (e: js.Dynamic) => {
      val data = e.data
      if (data != null && !js.isUndefined(data) && !js.isUndefined(data.everyui)) {
        val kind = String.valueOf(data.everyui)
        if (kind == "push") {
          val pushed = message(data.message)
          PushMark.wanted(pushed.onlyFor)(() => Push.received @= pushed)
        }
        else if (kind == "open") Push.tapped(message(data.message))
        else if (kind == "act")
          Push.chose(PushAction(String.valueOf(data.id), message(data.message), reply(data.text)), go = true)
        // a reply or a background button the worker's push module handled (WebPushModule): told, never sent again
        else if (kind == "handled")
          Push.handled @= PushAction(String.valueOf(data.id), message(data.message), reply(data.text))
        else if (kind == "data") {
          val keys = data.data.asInstanceOf[js.Dictionary[Any]].toMap.map((k, v) => k -> String.valueOf(v))
          PushMark.wanted(keys.getOrElse(PushMessage.onlyForKey, ""))(() => Push.dataArrived(keys, front = true).start())
        }
        else if (kind == "subscription") Push.tokens @= PushToken("webpush", String.valueOf(data.subscription))
      }
    })
  }

  /** A button the page was opened for (the service worker's `everyui-action` and `everyui-push`), taken out of the
    * address and heard by `Push.acted` on the next turn; the page is already at its path. */
  private def started(): Unit = {
    val params = new dom.URLSearchParams(dom.window.location.search)
    val id = Option(params.get("everyui-action")).getOrElse("")
    if (id.nonEmpty) {
      val pushed = try message(js.JSON.parse(Option(params.get("everyui-push")).getOrElse("{}")))
        catch { case _: Throwable => PushMessage("", "", None) }
      params.delete("everyui-action")
      val text = Option(params.get("everyui-text"))
      params.delete("everyui-push")
      params.delete("everyui-text")
      val rest = params.toString
      dom.window.history.replaceState(dom.window.history.state, "",
        dom.window.location.pathname + (if (rest.isEmpty) "" else "?" + rest) + dom.window.location.hash)
      dom.window.setTimeout(() => Push.chose(PushAction(id, pushed, text), go = false), 0)
    }
  }

  def permission(done: Permission => Unit): Unit = done(
    if (!supported()) Permission.Refused
    else String.valueOf(window.Notification.permission) match {
      case "granted" => Permission.Granted
      case "denied" => Permission.Refused
      case _ => Permission.NotAsked
    })

  def permit(done: Boolean => Unit): Unit =
    if (!supported()) done(false)
    else window.Notification.requestPermission().asInstanceOf[js.Promise[String]]
      .`then`[Unit]((answer: String) => done(answer == "granted"))
      .`catch`[Unit]((_: Any) => done(false))

  /** The page's service worker's subscription with `key`: the one it has (unless it was made with another key, which
    * is let go first), or a new one, which asks for the permission if it has not been given. */
  def subscribe(key: String, done: PushAnswer => Unit): Unit =
    if (!supported()) done(PushAnswer.PushUnsupported)
    else registration { found =>
      found match {
        case None => done(PushAnswer.PushFailed("No service worker on the page: WebApp.write installs one"))
        case Some(r) =>
          val manager = r.pushManager
          val wanted = Base64Url.decode(key)
          val subscribed = (s: js.Dynamic) => done(PushAnswer.Subscribed(PushToken("webpush", js.JSON.stringify(s.toJSON()))))
          val fresh = () => manager.subscribe(js.Dynamic.literal(userVisibleOnly = true, applicationServerKey = wanted))
            .asInstanceOf[js.Promise[js.Dynamic]]
          manager.getSubscription().asInstanceOf[js.Promise[js.Dynamic]]
            .`then`[js.Dynamic] { (existing: js.Dynamic) =>
              if (existing == null) fresh()
              else if (sameKey(existing, wanted)) js.Promise.resolve[js.Dynamic](existing)
              else existing.unsubscribe().asInstanceOf[js.Promise[Any]].`then`[js.Dynamic]((_: Any) => fresh())
            }
            .`then`[Unit]((s: js.Dynamic) => subscribed(s))
            .`catch`[Unit] { (e: Any) =>
              val refused = WebErrors.name(e) == "NotAllowedError" || String.valueOf(window.Notification.permission) == "denied"
              done(if (refused) PushAnswer.PushDenied else PushAnswer.PushFailed(WebErrors.message(e)))
            }
      }
    }

  def unsubscribe(done: () => Unit): Unit =
    if (!supported()) done()
    else registration {
      case None => done()
      case Some(r) => r.pushManager.getSubscription().asInstanceOf[js.Promise[js.Dynamic]]
        .`then`[Any]((s: js.Dynamic) => if (s == null) js.Promise.resolve[Any](()) else s.unsubscribe().asInstanceOf[js.Promise[Any]])
        .`then`[Unit]((_: Any) => done())
        .`catch`[Unit]((_: Any) => done())
    }

  /** No push service to hand data to here: the service worker's own push is what delivers. */
  def deliver(data: Map[String, String]): Unit = ()

  /** The mark of who is signed in kept where the service worker reads it (`Push.onlyFor`), "" forgetting it. */
  def onlyFor(mark: String, done: Boolean => Unit): Unit = if (supported()) PushMark.keep(mark, done) else done(true)

  /** `message` shown by the page's service worker as it shows a push (`Push.show`): its keys as sent
    * (`PushMessage.fields`) handed to the worker (`{everyui: "show", keys}`), which shows it whether or not a window
    * of the app is in sight. `done` once it is handed over; at once, and nothing shown, where the page has no worker
    * (or one written before 0.1.98, which does not know the message). */
  def show(message: PushMessage, done: () => Unit): Unit =
    if (!supported()) done()
    else registration {
      case None => done()
      case Some(r) =>
        val worker = r.active
        if (worker != null && !js.isUndefined(worker))
          worker.postMessage(js.Dynamic.literal(everyui = "show", keys = js.Dictionary(message.fields.toSeq*)))
        done()
    }

  /** The notifications the page's service worker shows with `tag` closed. */
  def close(tag: String): Unit = if (supported()) registration {
    case None => ()
    case Some(r) => r.getNotifications(js.Dynamic.literal(tag = tag)).asInstanceOf[js.Promise[js.Array[js.Dynamic]]]
      .`then`[Unit]((shown: js.Array[js.Dynamic]) => shown.foreach(_.close()))
      .`catch`[Unit]((_: Any) => ())
  }

  /** Every notification of the app's closed: those its service worker shows, whichever page or push they came from, and
    * this page's own (`Notices`). */
  def closeAll(): Unit = Notices.closeAll(() => ())

  /** The notifications are all a browser has of the person who signed out besides the mark (`Push.signedOut`). */
  def signedOut(done: () => Unit): Unit = Notices.closeAll(done)

  /** A browser has no channels: a notification's sound and importance are the browser's, so nothing to declare. */
  def declare(channels: List[PushChannel]): Unit = ()

  /** No page of a browser's settings for one kind of notification: false. */
  def channelSettings(id: String, done: Boolean => Unit): Unit = done(false)

  /** The page's service worker registration once it is running, or None where the page registered none. */
  private def registration(found: Option[js.Dynamic] => Unit): Unit =
    workers.getRegistration().asInstanceOf[js.Promise[js.UndefOr[js.Dynamic]]]
      .`then`[Unit] { (r: js.UndefOr[js.Dynamic]) =>
        if (r.isEmpty) found(None)
        else workers.ready.asInstanceOf[js.Promise[js.Dynamic]].`then`[Unit]((ready: js.Dynamic) => found(Some(ready)))
      }
      .`catch`[Unit]((_: Any) => found(None))

  private def sameKey(subscription: js.Dynamic, key: Uint8Array): Boolean = {
    val had = subscription.options.applicationServerKey
    had != null && !js.isUndefined(had) && {
      val bytes = new Uint8Array(had.asInstanceOf[scala.scalajs.js.typedarray.ArrayBuffer])
      bytes.length == key.length && (0 until key.length).forall(i => bytes(i) == key(i))
    }
  }

  /** A reply's words as the service worker handed them over, where the browser took any. */
  private def reply(v: js.Dynamic): Option[String] =
    if (v == null || js.isUndefined(v)) None else Some(String.valueOf(v))

  /** A push as the service worker hands it over (its own reading of the keys, `WebApp.worker`), as a `PushMessage`. */
  private[everyui] def message(m: js.Dynamic): PushMessage = {
    val text = (v: js.Dynamic) => if (v == null || js.isUndefined(v)) "" else String.valueOf(v)
    val some = (v: js.Dynamic) => Some(text(v)).filter(_.nonEmpty)
    val buttons = if (js.isUndefined(m.actions) || m.actions == null) Vector.empty[PushButton]
      else PushButton.parse(js.JSON.stringify(m.actions))
    val data = if (js.isUndefined(m.data) || m.data == null) Map.empty[String, String]
      else m.data.asInstanceOf[js.Dictionary[Any]].toMap.map((k, v) => k -> String.valueOf(v))
    val lines = if (js.isUndefined(m.lines) || m.lines == null) Vector.empty[String]
      else m.lines.asInstanceOf[js.Array[Any]].toVector.map(String.valueOf)
    PushMessage(text(m.title), text(m.body), some(m.path), some(m.tag), (m.renotify: Any) == true, buttons, data,
      some(m.group), (m.summary: Any) == true, lines, (m.silent: Any) == true, format = PushFormat.named(text(m.format)),
      noticeIcon = some(m.noticeIcon), noticeColor = PushMessage.colorOf(text(m.noticeColor)),
      noticePicture = some(m.noticePicture), conversation = PushConversation.of(Map(
        "noticeConversation" -> text(m.noticeConversation),
        "noticeConversationTitle" -> text(m.noticeConversationTitle),
        "noticeConversationPicture" -> text(m.noticeConversationPicture),
        "noticeSenderName" -> text(m.noticeSenderName),
        "noticeSenderPicture" -> text(m.noticeSenderPicture),
        "noticeIsGroup" -> (if ((m.noticeIsGroup: Any) == true) "true" else ""))),
      picture = NoticeImage.of(Map(NoticeImage.urlKey -> text(m.noticeImage), NoticeImage.typeKey -> text(m.noticeImageType))),
      visibility = NoticeVisibility.of(Map(NoticeVisibility.key -> text(m.visibility),
        NoticeVisibility.titleKey -> text(m.publicTitle), NoticeVisibility.bodyKey -> text(m.publicBody))),
      onlyFor = text(m.onlyFor))
  }
}
