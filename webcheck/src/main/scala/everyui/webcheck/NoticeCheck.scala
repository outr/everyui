package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.sbt.{WebApp, WebAppManifest}
import fabric.*
import fabric.io.JsonParser
import rapid.*

import java.net.{InetSocketAddress, URLEncoder}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import scala.concurrent.duration.DurationInt

/** The page's own notices with an importance and buttons (`Platform.showNotice`, `Notice.importance` and `actions`) in
  * a real (headless, muted) Chrome: the example's linked page made installable as an app's build makes it
  * (`WebApp.write`: its service worker), served at http://127.0.0.1:<port>, the notifications' permission given through
  * the DevTools protocol (`Browser.grantPermissions`: no prompt, no person), and `demo=notices&post=1` showing four.
  * Checks, through the worker's registration (`getNotifications`): the urgent one kept until answered
  * (`requireInteraction`) with Open and Pause as its actions and their work in its data, the quiet and the silent ones
  * silent, the default one neither; then the worker's hand-back of each button as the page hears it (a message from the
  * worker): Pause runs the app's `BackgroundApp.onNoticeAction` (ExampleBackground: "notice n-high action pause"), Open
  * takes the app to /notices/opened; and the page opened by the worker for a Pause with no window open
  * (what was pressed kept in the store they share, and named in the address) runs it once as it registers its
  * BackgroundApp, and takes the name out of its address, while an address that says itself what was pressed, or names
  * what the worker did not keep, runs nothing.
  * The worker's own routing is WebAppNoticeSpec's (seo), in Node. Exits 1 where a check fails.
  *
  *   NoticeCheck <page dir> [--chrome <binary>]   (sbt webcheck/noticeCheck)
  */
object NoticeCheck extends RapidApp {
  private val usage = "usage: NoticeCheck <page dir> [--chrome <binary>]"

  private def contentType(name: String): String =
    if (name.endsWith(".html")) "text/html; charset=utf-8"
    else if (name.endsWith(".js") || name.endsWith(".mjs")) "text/javascript; charset=utf-8"
    else if (name.endsWith(".json") || name.endsWith(".webmanifest")) "application/json"
    else if (name.endsWith(".css")) "text/css"
    else if (name.endsWith(".png")) "image/png"
    else if (name.endsWith(".svg")) "image/svg+xml"
    else if (name.endsWith(".woff2")) "font/woff2"
    else if (name.endsWith(".wasm")) "application/wasm"
    else "application/octet-stream"

  // the page's directory copied, to be made installable without touching the build's
  private def copied(from: Path, to: Path): Unit = Files.walk(from).forEach { p =>
    val there = to.resolve(from.relativize(p).toString)
    if (Files.isDirectory(p)) Files.createDirectories(there)
    else Files.copy(p, there, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
  }

  private def removed(p: Path): Unit = if (Files.exists(p)) {
    if (Files.isDirectory(p)) Files.list(p).forEach(removed)
    Files.delete(p)
  }

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val source = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath
    val dir = Paths.get("webcheck", "out", "notice-page").toAbsolutePath
    removed(dir)
    Files.createDirectories(dir)
    copied(source, dir)
    WebApp.write(dir.toFile, WebAppManifest("Notices"), "notice-check")
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath.stripPrefix("/")
      val file = dir.resolve(if (asked.isEmpty) "index.html" else asked).normalize()
      if (file.startsWith(dir) && Files.isRegularFile(file)) {
        val bytes = Files.readAllBytes(file)
        x.getResponseHeaders.set("Content-Type", contentType(file.getFileName.toString))
        x.getResponseHeaders.set("Cache-Control", "no-store")
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else x.sendResponseHeaders(404, -1)
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    val origin = "http://127.0.0.1:" + site.getAddress.getPort.toString

    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[notices] ok " else "[notices] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    def said(b: DevTools, text: String): Task[Boolean] =
      DevTools.until(Task(b.lines.toArray.exists(_.toString.contains(text))), 30.0)(identity)

    // what the worker's registration shows, as JSON, read once the four are there
    val shown = """window.__shown = undefined;
      |navigator.serviceWorker.ready.then(r => r.getNotifications()).then(ns => {
      |  window.__shown = JSON.stringify(ns.map(n => ({ title: n.title, tag: n.tag, silent: n.silent,
      |    requireInteraction: n.requireInteraction, actions: (n.actions || []).map(a => a.action + ':' + a.title),
      |    data: n.data || null })));
      |});
      |return true;""".stripMargin
    def notices(b: DevTools): Task[Vector[Json]] = b.eval(shown).flatMap { _ =>
      DevTools.until(b.value("return window.__shown || ''"), 10.0)(_.asString.nonEmpty)
        .map(j => JsonParser(j.asString).asVector)
    }
    def handBack(message: String): String =
      "navigator.serviceWorker.dispatchEvent(new MessageEvent('message', { data: " + message + " })); return true;"

    val all = DevTools.around(chrome) { b =>
      for {
        _ <- b.send("Browser.grantPermissions", obj("origin" -> str(origin), "permissions" -> arr(str("notifications"))))
        _ <- b.navigate(origin + "/?demo=notices")
        // the worker running and the page in its hands before the notices, as an installed app's is
        _ <- DevTools.until(b.value("return !!navigator.serviceWorker.controller"), 30.0)(_.asBoolean).flatMap { c =>
          if (c.asBoolean) Task.unit else b.navigate(origin + "/?demo=notices")
        }
        _ <- b.navigate(origin + "/?demo=notices&post=1")
        posted <- said(b, "notices: posted")
        found <- DevTools.until(notices(b), 20.0)(_.size >= 4)
        _ = {
          check("the demo posted its notices", posted)
          def by(tag: String): Json = found.find(_("tag").asString == tag).getOrElse(obj())
          val high = by("n-high")
          check("four shown by the worker (" + found.map(_("tag").asString).mkString(", ") + ")", found.size == 4)
          check("the urgent one kept until answered, not silent", high.get("requireInteraction").exists(_.asBoolean) &&
            !high.get("silent").exists(_.asBoolean))
          check("with Open and Pause as its actions (" + high.get("actions").map(a => fabric.io.JsonFormatter.Compact(a)).getOrElse("") + ")",
            high.get("actions").map(_.asVector.map(_.asString)).contains(Vector("a0:Open", "a1:Pause")))
          val data = high.get("data").getOrElse(obj())
          check("and their work in its data", data.get("tag").map(_.asString).contains("n-high") &&
            data.get("actions").exists(_.asVector.map(a => (a("id").asString, a("run").asBoolean)) ==
              Vector(("a0", false), ("a1", true))) &&
            data.get("actions").exists(_.asVector(0)("path").asString == "/notices/opened") &&
            data.get("actions").exists(a => a.asVector(1)("name").asString == "pause" &&
              a.asVector(1)("args")("n").asString == "2"))
          check("the quiet and the silent ones silent, neither kept",
            List("n-low", "n-min").forall(t => by(t).get("silent").exists(_.asBoolean) &&
              !by(t).get("requireInteraction").exists(_.asBoolean)))
          check("the default one neither silent nor kept", !by("n-default").get("silent").exists(_.asBoolean) &&
            !by("n-default").get("requireInteraction").exists(_.asBoolean))
        }
        // Pause, as the worker hands it back: the app's BackgroundApp runs it, the window where it is
        _ <- b.eval(handBack("{ everyui: 'notice-act', notice: 'n-high', path: '', run: true, name: 'pause', args: { n: '2' } }"))
        paused <- said(b, "example background: notice n-high action pause with the app open")
        _ = check("Pause handed back runs ExampleBackground's onNoticeAction", paused)
        // Open: the app at its path
        _ <- b.eval(handBack("{ everyui: 'notice-act', notice: 'n-high', path: '/notices/opened', run: false, name: '', args: {} }"))
        opened <- said(b, "notices: opened at /notices/opened")
        _ = check("Open handed back takes the app to /notices/opened", opened)
        // a page the worker opened for a Pause with no window open
        _ <- b.eval("window.__kept = false; const asked = indexedDB.open('everyui-push', 1);" +
          "asked.onupgradeneeded = () => asked.result.createObjectStore('kept');" +
          "asked.onsuccess = () => { const db = asked.result; const change = db.transaction('kept', 'readwrite');" +
          "change.oncomplete = () => { db.close(); window.__kept = true; };" +
          "change.objectStore('kept').put({ pressedAt: Date.now(), everyui: 'notice-act', notice: 'n-high', path: ''," +
          "run: true, name: 'resume', args: {} }, 'everyui-notice-press:t1'); }; return true;")
        kept <- DevTools.until(b.value("return window.__kept"), 10.0)(_.asBoolean)
        _ = check("a press kept as the worker keeps it", kept.asBoolean)
        // a link anyone could write: what it says was pressed, and a press nobody kept
        asked = URLEncoder.encode("{\"notice\":\"n-high\",\"name\":\"forged\",\"args\":{}}", UTF_8)
        _ <- b.navigate(origin + "/?demo=notices&everyui-notice-action=" + asked)
        unheard <- said(b, "a button told in the address not heard")
        _ <- b.navigate(origin + "/?demo=notices&everyui-notice-press=guessed")
        unkept <- said(b, "no such press kept, none heard")
        _ = check("neither an address's own words nor a guessed name run anything", unheard && unkept &&
          !b.lines.toArray.exists(_.toString.contains("action forged")))
        _ <- b.navigate(origin + "/?demo=notices&everyui-notice-press=t1")
        resumed <- said(b, "example background: notice n-high action resume")
        address <- b.value("return location.href")
        _ = {
          check("a page opened for an action runs it as it registers its BackgroundApp", resumed)
          check("and takes it out of its address (" + address.asString + ")", !address.asString.contains("everyui-notice"))
        }
        _ <- b.navigate(origin + "/?demo=notices&everyui-notice-press=t1")
        again <- DevTools.until(Task(b.lines.toArray.count(_.toString.contains("no such press kept"))), 30.0)(_ >= 2)
        _ = {
          check("the same name a second time runs nothing", again >= 2 &&
            b.lines.toArray.count(_.toString.contains("notice n-high action resume")) == 1)
          check("no error in the page", !b.lines.toArray.exists(_.toString.contains("[uncaught]")))
        }
      } yield ()
    }
    all.guarantee(Task {
      site.stop(0)
      removed(dir)
    }).map { _ =>
      println(if (failed.isEmpty) "[notices] all passed" else "[notices] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
