package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.sbt.{WebApp, WebAppManifest}
import fabric.*
import fabric.io.JsonParser
import rapid.*

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import scala.concurrent.duration.DurationInt

/** The web app's service worker with a push module (`WebPushModule`, 0.1.98) in a real (headless, muted) Chrome: a
  * page of its own made installable as an app's build makes it (`WebApp.write` with the module's `push`), its module a
  * plain script in `everyui-workers/push/` (the contract `self.everyuiPush`), served at http://127.0.0.1:<port>, the
  * notifications' permission given through the DevTools protocol. With the page left for another origin (so no window
  * of the app is open, as with the app closed), data pushes are delivered to the worker by the DevTools protocol
  * (`ServiceWorker.deliverPushMessage`), and the notifications shown are read once the page is back
  * (`getNotifications`): the module's own words for one it opens ("Ann", "Lunch on Friday?", under the push's tag and
  * with its path), the push's own title and body as its stand-in for one it throws on and one it does not answer in
  * time, the module's stand-in words for one with none of its own that it answers with none, and a push the page
  * shows (`{everyui: "show"}`, `Push.show`); and one that names who it is for ("onlyFor", 0.1.107) shown only where that
  * is the mark the page kept in IndexedDB (as `PushMark` keeps it). Clicks and replies are WebAppPushModuleSpec's (seo), in Node. Exits 1
  * where a check fails.
  *
  *   PushModuleCheck [--chrome <binary>]   (sbt webcheck/pushModuleCheck)
  */
object PushModuleCheck extends RapidApp {
  private val page =
    """<!doctype html><html><head><meta charset="utf-8"><title>Push module</title></head>
      |<body><p>The push module's check</p></body></html>
      |""".stripMargin

  // the app's module, in plain JavaScript: "mode" says what it does with a push
  private val module =
    """self.everyuiPush = {
      |  onPush: (keys, context) => {
      |    const mode = keys.mode || 'open';
      |    if (mode === 'throw') throw new Error('could not open it');
      |    if (mode === 'slow') return new Promise(() => {});
      |    if (mode === 'none') return null;
      |    const words = String(keys.sealed || '').split('').reverse().join('');
      |    return Promise.resolve({ title: 'Ann', body: words, noticeConversation: 'c1', noticeSenderName: 'Ann',
      |      conversationId: 'c1', windows: String(context.windows) });
      |  }
      |};
      |""".stripMargin

  private def removed(p: Path): Unit = if (Files.exists(p)) {
    if (Files.isDirectory(p)) Files.list(p).forEach(removed)
    Files.delete(p)
  }

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val dir = Paths.get("webcheck", "out", "push-module-page").toAbsolutePath
    removed(dir)
    Files.createDirectories(dir.resolve("everyui-workers/push"))
    Files.write(dir.resolve("index.html"), page.getBytes(UTF_8))
    Files.write(dir.resolve("everyui-workers/push/push.js"), module.getBytes(UTF_8))
    Files.write(dir.resolve("elsewhere.html"), "<!doctype html><title>Elsewhere</title><p>Elsewhere</p>".getBytes(UTF_8))
    // what WebPushModule.json writes for a worker of one plain script, its time short so the slow one is seen
    val push = obj("name" -> str("push"), "scripts" -> arr(str("everyui-workers/push/push.js")), "main" -> Null,
      "wasm" -> Null, "init" -> str("bindgen"), "global" -> str("wasm_bindgen"), "title" -> str("Push check"),
      "body" -> str("New notification"), "wait" -> num(1500))
    WebApp.write(dir.toFile, WebAppManifest("Push check"), "push-module-check", Some(push))
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath.stripPrefix("/")
      val file = dir.resolve(if (asked.isEmpty) "index.html" else asked).normalize()
      if (file.startsWith(dir) && Files.isRegularFile(file)) {
        val bytes = Files.readAllBytes(file)
        val name = file.getFileName.toString
        x.getResponseHeaders.set("Content-Type",
          if (name.endsWith(".html")) "text/html; charset=utf-8"
          else if (name.endsWith(".js")) "text/javascript; charset=utf-8"
          else if (name.endsWith(".webmanifest")) "application/json"
          else "application/octet-stream")
        x.getResponseHeaders.set("Cache-Control", "no-store")
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else x.sendResponseHeaders(404, -1)
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    val port = site.getAddress.getPort.toString
    val origin = "http://127.0.0.1:" + port
    // another origin (another host name for the same server), where the app has no window
    val away = "http://localhost:" + port + "/elsewhere.html"

    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[push-module] ok " else "[push-module] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    val shown = """window.__shown = undefined;
      |navigator.serviceWorker.ready.then(r => r.getNotifications()).then(ns => {
      |  window.__shown = JSON.stringify(ns.map(n => ({ title: n.title, body: n.body, tag: n.tag, data: n.data || null })));
      |});
      |return true;""".stripMargin
    def notices(b: DevTools): Task[Vector[Json]] = b.eval(shown).flatMap { _ =>
      DevTools.until(b.value("return window.__shown || ''"), 10.0)(_.asString.nonEmpty)
        .map(j => JsonParser(j.asString).asVector)
    }
    val registration = new java.util.concurrent.atomic.AtomicReference[String]("")
    def pushed(b: DevTools, keys: (String, String)*): Task[Unit] =
      b.send("ServiceWorker.deliverPushMessage", obj("origin" -> str(origin + "/"),
        "registrationId" -> str(registration.get), "data" -> str(fabric.io.JsonFormatter.Compact(
          obj(keys.map((k, v) => k -> (str(v): Json))*))))).unit

    val all = DevTools.around(chrome) { b =>
      b.listen { (method, params) =>
        if (method == "ServiceWorker.workerRegistrationUpdated")
          params.get("registrations").toVector.flatMap(_.asVector).foreach { r =>
            if (r("scopeURL").asString.startsWith(origin) && !r.get("isDeleted").exists(_.asBoolean))
              registration.set(r("registrationId").asString)
          }
      }
      for {
        _ <- b.send("Browser.grantPermissions", obj("origin" -> str(origin), "permissions" -> arr(str("notifications"))))
        _ <- b.send("ServiceWorker.enable")
        _ <- b.navigate(origin + "/")
        controlled <- DevTools.until(b.value("return !!navigator.serviceWorker.controller"), 30.0)(_.asBoolean)
        _ <- if (controlled.asBoolean) Task.unit else b.navigate(origin + "/")
        found <- DevTools.until(Task(registration.get), 20.0)(_.nonEmpty)
        _ = check("the worker registered (" + found + ")", found.nonEmpty)
        _ = check("the worker names the module",
          new String(Files.readAllBytes(dir.resolve("sw.js")), UTF_8).contains("everyui-workers/push/push.js"))
        // who is signed in, kept as the page keeps it (PushMark)
        _ <- b.eval("window.__kept = false; const asked = indexedDB.open('everyui-push', 1);" +
          "asked.onupgradeneeded = () => asked.result.createObjectStore('kept');" +
          "asked.onsuccess = () => { const db = asked.result;" +
          "const change = db.transaction('kept', 'readwrite', { durability: 'strict' });" +
          "change.oncomplete = () => { db.close(); window.__kept = true; };" +
          "change.objectStore('kept').put('s-1', 'onlyFor'); }; return true;")
        marked <- DevTools.until(b.value("return window.__kept"), 10.0)(_.asBoolean)
        _ = check("the mark kept", marked.asBoolean)
        // no window of the app: the page on another origin
        _ <- b.navigate(away)
        _ <- pushed(b, "dataOnly" -> "true", "title" -> "Voidcraft", "body" -> "New message", "tag" -> "c:1",
          "path" -> "/c/1", "mode" -> "open", "sealed" -> "?yadirF no hcnuL")
        _ <- pushed(b, "dataOnly" -> "true", "title" -> "Voidcraft", "body" -> "New message", "tag" -> "c:2",
          "mode" -> "throw")
        _ <- pushed(b, "dataOnly" -> "true", "title" -> "Voidcraft", "body" -> "New message", "tag" -> "c:3",
          "mode" -> "slow")
        _ <- pushed(b, "tag" -> "c:4", "mode" -> "none", "sync" -> "mail")
        _ <- pushed(b, "title" -> "Mine", "tag" -> "c:5", "onlyFor" -> "s-1")
        _ <- pushed(b, "title" -> "Another's", "tag" -> "c:6", "onlyFor" -> "s-2")
        _ <- Task.sleep(4.seconds)
        _ <- b.navigate(origin + "/")
        list <- DevTools.until(notices(b), 20.0)(_.size >= 5)
        _ = {
          def by(tag: String): Json = list.find(_("tag").asString == tag).getOrElse(obj())
          def words(tag: String): (String, String) =
            (by(tag).get("title").map(_.asString).getOrElse(""), by(tag).get("body").map(_.asString).getOrElse(""))
          check("five shown (" + list.map(_("tag").asString).mkString(", ") + ")", list.size == 5)
          check("the one for who is signed in among them (" + words("c:5") + "), not the one for another",
            words("c:5")._1 == "Mine" && words("c:6")._1.isEmpty)
          check("the module's words for the one it opened (" + words("c:1") + ")", words("c:1") == ("Ann", "Lunch on Friday?"))
          check("with the push's path, and no window open", by("c:1").get("data").exists(d =>
            d.get("path").map(_.asString).contains("/c/1") &&
              d.get("data").exists(_.get("windows").map(_.asString).contains("0"))))
          check("the push's own words for the one it threw on (" + words("c:2") + ")", words("c:2") == ("Voidcraft", "New message"))
          check("and for the one it did not answer in time (" + words("c:3") + ")", words("c:3") == ("Voidcraft", "New message"))
          check("the module's stand-in for one with no words that it answered with none (" + words("c:4") + ")",
            words("c:4") == ("Push check", "New notification"))
        }
        // a push the page shows (Push.show), whatever is in sight
        _ <- b.eval("navigator.serviceWorker.ready.then(r => r.active.postMessage({ everyui: 'show', keys: " +
          "{ title: 'Shown', body: 'by the page', tag: 's:1' } })); return true;")
        _ <- Task.sleep(1.seconds)
        again <- DevTools.until(notices(b), 10.0)(_.exists(_("tag").asString == "s:1"))
        _ = check("a push the page shows is shown", again.exists(n => n("tag").asString == "s:1" &&
          n("title").asString == "Shown"))
      } yield ()
    }
    all.guarantee(Task {
      site.stop(0)
      removed(dir)
    }).map { _ =>
      println(if (failed.isEmpty) "[push-module] all passed" else "[push-module] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
