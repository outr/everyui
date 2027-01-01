package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import fabric.*
import rapid.*

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.CopyOnWriteArrayList
import scala.concurrent.duration.*

/** The example app (its web build: `demo=tv`, TvDemo) as a Vizio TV runs it: a page on a server, opened by its address, in
  * a headless Chrome. Vizio's library is a stand-in, served where the TV serves its own (localhost:12345), which records
  * what is asked of it and says it is in as the real one is said to; what it checks is what EveryUI does with it, not
  * what a TV does, which nobody here has seen. It checks that:
  *
  *  - the address's word (`host=vizio`), on a page whose head allows it, makes it a Vizio: its kind, the focus always
  *    drawn, the screen 960 by 540 units at 1080p; on a page that does not, it stays a browser's;
  *  - the library is loaded once its events are listened for, and what it says of the device is read;
  *  - a key nothing names is logged once; Back (a Backspace, with no field typed in) goes back, and at the root leaves by
  *    the library's `exitApplication()`, once;
  *  - with its text to speech turned on, what has the focus is said, and each thing it moves to, and nothing once off;
  *  - its caption switch reaches the app (the handler bound), and what it does not understand of it is logged;
  *  - with no library there, the app runs all the same and leaves by `window.close()`.
  *
  *   VizioCheck <page dir> [--chrome <binary>]   (sbt webcheck/vizioCheck) */
object VizioCheck extends RapidApp {
  private val library =
    """window.everyuiAsked = [];
      |window.everyuiCaptions = null;
      |window.VIZIO = {
      |  exitApplication: function () { everyuiAsked.push("exit"); },
      |  getDeviceInformation: function () { return { MODEL_NAME: "V505-G9", SYSTEM_INFO: { VERSION: "5.20.2" } }; },
      |  setClosedCaptionHandler: function (f) { everyuiCaptions = f; f(true); },
      |  getClosedCaptionStyles: function (f) { f({ size: "large" }); },
      |  Chromevox: { play: function (words) { everyuiAsked.push("say " + words); } }
      |};
      |document.dispatchEvent(new CustomEvent("VIZIO_LIBRARY_DID_LOAD"));
      |""".stripMargin

  private def serve(port: Int)(answer: HttpExchange => Option[(String, Array[Byte])]): HttpServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0)
    server.createContext("/", (e: HttpExchange) => {
      answer(e) match {
        case Some((kind, bytes)) =>
          e.getResponseHeaders.set("Content-Type", kind)
          e.sendResponseHeaders(200, bytes.length.toLong)
          e.getResponseBody.write(bytes)
        case None => e.sendResponseHeaders(404, -1L)
      }
      e.close()
    })
    server.start()
    server
  }

  // the app's files, its page's head allowing the word but under /plain/
  private def files(dir: Path)(e: HttpExchange): Option[(String, Array[Byte])] = {
    val plain = e.getRequestURI.getPath.startsWith("/plain/")
    val path = e.getRequestURI.getPath.stripPrefix("/plain").stripPrefix("/")
    val file = dir.resolve(if (path.isEmpty) "index.html" else path).normalize
    if (!file.startsWith(dir) || !Files.isRegularFile(file)) None
    else if (file.getFileName.toString == "index.html") {
      val page = new String(Files.readAllBytes(file), UTF_8)
      val allowed = if (plain) page
        else page.replaceFirst("<head>", "<head><meta name=\"everyui-hosts\" content=\"vizio\">")
      Some(("text/html; charset=utf-8", allowed.getBytes(UTF_8)))
    }
    else Some((if (path.endsWith(".js")) "text/javascript" else "application/octet-stream", Files.readAllBytes(file)))
  }

  override def run(args: List[String]): Task[Unit] = {
    val dir = Paths.get(args.headOption.getOrElse(sys.error("usage: VizioCheck <page dir> [--chrome <binary>]")))
      .toAbsolutePath.normalize
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val lines = new CopyOnWriteArrayList[String]()
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[vizio] ok " else "[vizio] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    val app = serve(0)(files(dir))
    val at = "http://127.0.0.1:" + app.getAddress.getPort
    val tv = serve(12345)(e => if (e.getRequestURI.getPath.endsWith("/vizio-companion-lib.js"))
      Some(("text/javascript", library.getBytes(UTF_8))) else None)
    DevTools.around(chrome) { browser =>
      browser.onLine { line =>
        lines.add(line)
        println(line)
        System.out.flush()
      }
      def count(part: String): Int = lines.toArray.count(_.toString.contains(part))
      def heard(part: String, times: Int = 1): Task[Boolean] =
        DevTools.until(Task(count(part) >= times))(identity)
      def press(code: Int, name: String): Task[Unit] = for {
        _ <- browser.eval(s"""["keydown", "keyup"].forEach(function (t) {
          var e = new KeyboardEvent(t, { key: "$name", keyCode: $code, which: $code, bubbles: true, cancelable: true });
          (document.activeElement || document).dispatchEvent(e); }); return 0""")
        _ <- Task.sleep(300.millis)
      } yield ()
      def event(name: String): Task[Unit] =
        browser.eval(s"""document.dispatchEvent(new CustomEvent("$name")); return 0""").unit
      def asked: Task[List[String]] =
        browser.value("return window.everyuiAsked || []").map(_.asVector.toList.map(_.asString))
      def said(before: Int): Task[List[String]] = asked.map(_.drop(before))
      def start(path: String, shown: Int): Task[Boolean] =
        browser.navigate(at + path).flatMap(_ => heard("tv: home shown", shown))
      for {
        _ <- browser.addScript("window.everyuiClosed = 0; window.close = function () { window.everyuiClosed++; };")
        _ <- browser.size(1920, 1080, 1.0)
        up <- start("/?host=vizio&demo=tv", 1)
        _ = check("the address's word makes it a Vizio", up && count("tv: home shown (kind Vizio") == 1)
        named <- heard("Vizio: Vizio V505-G9, version 5.20.2")
        _ = check("its library is loaded, and says the model and the version", named)
        screen <- browser.value("return Math.round(window.innerHeight / parseFloat(getComputedStyle(document.documentElement)" +
          ".getPropertyValue('--everyui-ui-scale')))").map(_.asInt)
        _ = check("the screen is 540 units tall (" + screen + ")", screen == 540)
        styles <- heard("Vizio: caption styles {\"size\":\"large\"}")
        bound <- browser.value("return typeof window.everyuiCaptions == 'function'").map(_.asBoolean)
        _ <- browser.eval("everyuiCaptions({ shape: 1 }); return 0")
        odd <- heard("Vizio: captions said as {\"shape\":1}, not understood")
        _ = check("its caption switch is heard, and what is not understood of it is said", styles && bound && odd)
        _ <- press(9999, "Unidentified")
        _ <- press(9999, "Unidentified")
        _ = check("a key nothing names is logged, once", count("a key with no name, code 9999") == 1)
        quiet <- asked
        _ <- press(40, "ArrowDown")
        still <- asked
        _ <- event("VIZIO_TTS_ENABLED")
        now <- said(still.size)
        _ <- press(38, "ArrowUp")
        moved <- said(still.size + now.size)
        _ <- event("VIZIO_TTS_DISABLED")
        _ <- press(40, "ArrowDown")
        _ <- press(38, "ArrowUp")
        after <- said(still.size + now.size + moved.size)
        _ = check("speech on says what has the focus (" + now.mkString("; ") + ") and where it goes (" + moved.mkString("; ") +
          "), and nothing off", quiet.isEmpty && still.isEmpty && now.size == 1 && now.head.length > 4 && moved.nonEmpty &&
          moved != now && after.isEmpty)
        _ <- press(13, "Enter")
        open <- heard("tv: details shown")
        _ <- press(8, "Backspace")
        home <- heard("tv: home shown", 1)
        gone <- asked.map(_.contains("exit"))
        _ <- press(8, "Backspace")
        left <- DevTools.until(asked.map(_.count(_ == "exit")))(_ > 0)
        _ = check("Back goes back, and at the root leaves by the library, once", open && home && !gone && left == 1)
        _ <- browser.navigate(at + "/plain/?host=vizio&demo=tv")
        web <- heard("tv: home shown (kind Web")
        _ = check("a page that does not allow the word stays a browser's", web)
        _ = tv.stop(0)
        _ <- browser.navigate(at + "/?demo=tv")
        alone <- heard("tv: home shown (kind Vizio", 2)
        none <- heard("Vizio: no library here, and none needed")
        _ <- press(8, "Backspace")
        closed <- DevTools.until(browser.value("return window.everyuiClosed").map(_.asInt))(_ > 0)
        _ = check("the session keeps it one, which runs with no library and leaves by closing", alone && none && closed == 1)
        _ = check("no error of the page's", count("uncaught") == 0)
      } yield ()
    }.guarantee(Task {
      app.stop(0)
      tv.stop(0)
    }).map { _ =>
      println(if (failed.isEmpty) "[vizio] passed" else "[vizio] " + failed.size + " failed")
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
