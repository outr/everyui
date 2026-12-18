package everyui.worker

import everyui.push.{DataPushNotice, PushAction, PushFormat, PushMessage, ReplyOutcome}
import everyui.render.PushAccess
import rapid.Task

import scala.scalajs.js
import scala.util.{Failure, Success}

/** The app's push module in the web app's service worker, written in Scala: a `WebWorker`'s `entry` (linked on its own
  * by sbt-everyui, as a dedicated worker's is) that the worker imports as it starts, named by `WebApp.write`'s
  * `WebPushModule`. Its `main` serves the worker's pushes with the app's own code, as its `BackgroundApp` does on
  * Android: a data push turned into the notice to show (a decrypted message, `onPush`), a reply typed into a
  * notification (`onReply`, which the app seals and sends itself) and a button that runs in the background
  * (`onAction`, Mark read).
  *
  * {{{
  *   object PushModule {
  *     def main(args: Array[String]): Unit =
  *       if (ServiceWorkerPush.inServiceWorker) ServiceWorkerPush.serve(
  *         onPush = keys => ServiceWorkerPush.wasm().flatMap(mls => Sealed.open(mls, keys)).map {
  *           case Some(m) => DataPushNotice.NoticeOf(Sealed.notice(m))
  *           case None => DataPushNotice.StandInNotice
  *         },
  *         onReply = Some(a => Sealed.reply(a.message.data("conversationId"), a.text.getOrElse("")).map {
  *           case true => ReplyOutcome.ReplyClosed
  *           case false => ReplyOutcome.ReplyFailed()
  *         }),
  *         onAction = Some(a => Sealed.markRead(a.message.data("conversationId"))))
  *       else WorkerSide.serve(Crypto.handler)    // the same entry, started as the page's dedicated worker
  *   }
  * }}}
  *
  * It runs in the worker, with no page, no window and none of the app's screens: what it reaches is the worker's own
  * (`fetch`, IndexedDB, WebCrypto, the module's WebAssembly through `wasm`). It must not touch `everyui.push.Push`,
  * `Platform` or anything of the page's, which need a window. The JavaScript contract it fills (`self.everyuiPush`,
  * for a module written in plain JavaScript instead) is CONSUMING.md's "Decrypted pushes". (0.1.98) */
object ServiceWorkerPush {
  private def global: js.Dynamic = js.Dynamic.global.self
  // the worker's record of the module (sw.js sets it before it imports the module): its wasm() and its URL
  private def module: js.UndefOr[js.Dynamic] = global.everyuiPushModule.asInstanceOf[js.UndefOr[js.Dynamic]]

  /** Whether this runs as the push module of the web app's service worker (`WebApp.write`'s sw.js, with a
    * `WebPushModule`), rather than in a dedicated worker or a page. */
  def inServiceWorker: Boolean = js.typeOf(js.Dynamic.global.self) != "undefined" && module.isDefined

  /** The module's WebAssembly started, once, at the first ask: what wasm-bindgen's start answered
    * (`WasmInit.Bindgen`, its functions on its global as well) or the module's exports (`WasmInit.Instantiate`).
    * Fails where the module has none, or it cannot be started (a later ask tries again). */
  def wasm(): Task[js.Dynamic] = Task.defer {
    module.toOption match {
      case None => Task.error[js.Dynamic](new IllegalStateException("not in the service worker's push module"))
      case Some(m) =>
        val started = Task.completable[js.Dynamic]
        m.wasm().asInstanceOf[js.Promise[js.Dynamic]]
          .`then`[Unit] { (exports: js.Dynamic) =>
            started.success(exports)
            ()
          }
          .`catch`[Unit] { (e: Any) =>
            started.failure(new IllegalStateException("the push module's WebAssembly did not start: " + said(e)))
            ()
          }
        started
    }
  }

  /** The worker's pushes answered by the app: `onPush` for a data push that arrived with no window of the app in
    * sight, its keys as sent (less `dataOnly`, `close` and `noticeStandIn`): the notice to show (`NoticeOf`, completed
    * by the push's tag, path and group where it names none), none (`NoNotice`: an open window is handed the push as
    * `Push.data`, and with none open the stand-in is shown, as a browser shows something for every push), or the
    * stand-in (`StandInNotice`). `onReply`, where the app takes replies here, for a reply typed into a notification
    * (where the browser takes text): its words in `action.text`, the notification's push in `action.message`; the
    * browser has taken the notification away, so `ReplyUpdated(message)` shows `message` in its place,
    * `ReplyFailed(note)` the push again, quietly, with "Not sent: ..." (`note` where it is not "") for its words, and
    * `ReplyShown` and `ReplyClosed` nothing. `onAction`, where the app takes them here, for a button that runs in the
    * background (Mark read). Where the app gives none, a reply or a button is handed to a window of the app as before
    * (`Push.acted`); where it gives one, an open window is told it was handled (`Push.handled`) and nothing is sent by
    * EveryUI. A task that fails, or does not answer within the module's time (`WebPushModule.answerWithin`), is no
    * answer: for a data push, the stand-in. Once only. */
  def serve(onPush: Map[String, String] => Task[DataPushNotice],
            onReply: Option[PushAction => Task[ReplyOutcome]] = None,
            onAction: Option[PushAction => Task[Unit]] = None): Unit = {
    if (!js.isUndefined(global.everyuiPush)) throw new IllegalStateException("the push module serves already")
    val hooks = js.Dynamic.literal()
    hooks.onPush = ((keys: js.Dynamic, _: js.Dynamic) =>
      promised(onPush(read(keys)).map(notice))): js.Function2[js.Dynamic, js.Dynamic, js.Promise[js.Any]]
    onReply.foreach { reply =>
      hooks.onReply = ((chosen: js.Dynamic, _: js.Dynamic) => {
        val action = actionOf(chosen)
        promised(reply(action).map(outcome => replied(action, outcome)))
      }): js.Function2[js.Dynamic, js.Dynamic, js.Promise[js.Any]]
    }
    onAction.foreach { act =>
      hooks.onAction = ((chosen: js.Dynamic, _: js.Dynamic) =>
        promised(act(actionOf(chosen)).map(_ => (null: js.Any)))): js.Function2[js.Dynamic, js.Dynamic, js.Promise[js.Any]]
    }
    global.everyuiPush = hooks
  }

  /** The notice to show for `answer`, as the worker reads it: a push's keys, null for none, `{standIn: true}`. */
  private def notice(answer: DataPushNotice): js.Any = answer match {
    case DataPushNotice.NoticeOf(m) => keysOf(m)
    case DataPushNotice.NoNotice => null
    case DataPushNotice.StandInNotice => js.Dynamic.literal(standIn = true)
  }

  /** What is shown once a reply is handled: `ReplyUpdated`'s message, or the push again with the reply marked as not
    * sent; null for nothing. */
  private def replied(action: PushAction, outcome: ReplyOutcome): js.Any = outcome match {
    case ReplyOutcome.ReplyUpdated(m) => keysOf(m)
    case ReplyOutcome.ReplyFailed(note) =>
      keysOf(action.message.copy(body = ReplyOutcome.failedText(note, "Not sent", action.text.getOrElse("")),
        format = PushFormat.Plain, renotify = false, silent = true))
    case _ => null
  }

  /** `m` as the keys a push is sent with (`PushMessage.fields`), which the worker shows as it shows a push. */
  private def keysOf(m: PushMessage): js.Any = js.Dictionary(m.fields.toSeq*)

  /** The keys as the worker hands them over, every value text. */
  private def read(keys: js.Dynamic): Map[String, String] =
    if (keys == null || js.isUndefined(keys)) Map.empty
    else keys.asInstanceOf[js.Dictionary[Any]].toMap.map((k, v) => k -> String.valueOf(v))

  /** A button chosen, as the worker hands it over: `{id, text, message}`, the message its own reading of the push. */
  private def actionOf(chosen: js.Dynamic): PushAction = {
    val text = chosen.text
    PushAction(String.valueOf(chosen.id), PushAccess.message(chosen.message),
      if (text == null || js.isUndefined(text)) None else Some(String.valueOf(text)))
  }

  /** `task` as the promise the worker waits on, its failure the promise's. */
  private def promised(task: => Task[js.Any]): js.Promise[js.Any] = new js.Promise[js.Any]((resolve, reject) => {
    val started = try task catch { case e: Throwable => Task.error[js.Any](e) }
    started.attempt.map {
      case Success(answer) => resolve(answer)
      case Failure(e) => reject(Option(e.getMessage).filter(_.nonEmpty).getOrElse(e.getClass.getName))
    }.startUnit()
  })

  private def said(e: Any): String = e match {
    case t: Throwable => String.valueOf(t.getMessage)
    case other =>
      val d = other.asInstanceOf[js.Dynamic]
      if (other != null && !js.isUndefined(d.message)) String.valueOf(d.message) else String.valueOf(other)
  }
}
