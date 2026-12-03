package everyui.webcheck

import fabric.*
import fabric.io.{JsonFormatter, JsonParser}
import rapid.*

import java.net.http.{HttpClient, HttpRequest, HttpResponse, WebSocket}
import java.net.{ServerSocket, URI}
import java.nio.file.{Files, Path}
import java.util.concurrent.{CompletableFuture, CompletionStage, ConcurrentHashMap, CopyOnWriteArrayList}
import java.util.concurrent.atomic.AtomicInteger
import scala.concurrent.duration.*

/** A Chrome of any age driven over its DevTools protocol at the page's own endpoint, with nothing between: what a 2016
  * TV's Chromium 38 speaks as well as today's. A Chrome from 59 on runs headless; an older one has no headless mode and
  * opens a window on `$DISPLAY` (run it under `xvfb-run`). Where the protocol changed, the older way is taken where the
  * newer one is refused (`addScript`, `insertText`, `size`: the Page domain's metrics before Chromium 39's Emulation),
  * and the page's console is read from either domain.
  *
  * Its profile is a new directory under `java.io.tmpdir`, removed with it. Or one already running, a TV's among them, is
  * driven where it is (`attach`): webOS 3 answers at `http://<tv>:9998` once Developer Mode is on, and only the socket
  * is closed after. */
final class DevTools private (process: Option[Process], profile: Option[Path], val major: Int, socket: WebSocket) {
  private val ids = new AtomicInteger(0)
  private val waiting = new ConcurrentHashMap[Int, CompletableFuture[Json]]()
  private val listeners = new CopyOnWriteArrayList[(String, Json) => Unit]()
  private val readers = new CopyOnWriteArrayList[String => Unit]()

  /** Every line the page writes to its console, and every error it leaves uncaught ("[uncaught] ..."), so far. */
  val lines: CopyOnWriteArrayList[String] = new CopyOnWriteArrayList[String]()

  /** Hear each line of `lines` as it comes. */
  def onLine(f: String => Unit): Unit = readers.add(f)

  private def said(line: String): Unit = {
    lines.add(line)
    readers.forEach(_(line))
  }

  private[webcheck] def heard(message: Json): Unit = message.get("id") match {
    case Some(id) => Option(waiting.remove(id.asInt)).foreach(_.complete(message))
    case None =>
      val method = message("method").asString
      val params = message.get("params").getOrElse(obj())
      method match {
        case "Runtime.consoleAPICalled" =>
          said(params("args").asVector.map(a => a.get("value").map(text).getOrElse(
            a.get("description").map(_.asString).getOrElse(""))).mkString(" "))
        case "Console.messageAdded" if major < 54 =>
          // its words, and where it is an error, where it was thrown
          val m = params("message")
          val where = m.get("stack").orElse(m.get("stackTrace")).flatMap(s => s.get("callFrames").orElse(Some(s)))
            .filter(_.isArr).map(_.asVector.take(16).map(f => "\n    at " + f("functionName").asString + " (" +
              f("url").asString.split('/').last + ":" + f("lineNumber").asInt + ")").mkString).getOrElse("")
          said(m("text").asString + (if (m("level").asString == "error") where else ""))
        case "Runtime.exceptionThrown" =>
          val d = params("exceptionDetails")
          said("[uncaught] " + d.get("exception").flatMap(_.get("description")).map(_.asString)
            .getOrElse(d.get("text").map(_.asString).getOrElse("")))
        case _ => ()
      }
      listeners.forEach(_(method, params))
  }

  private def text(j: Json): String = j match {
    case Str(s, _) => s
    case other => JsonFormatter.Compact(other)
  }

  /** Hear each event the page sends: its method and params. */
  def listen(f: (String, Json) => Unit): Unit = listeners.add(f)

  /** A command and its whole answer: `result`, or `error` where the browser refused it. */
  def call(method: String, params: Json = obj()): Task[Json] = Task.defer {
    val id = ids.incrementAndGet()
    val answer = new CompletableFuture[Json]()
    waiting.put(id, answer)
    socket.sendText(JsonFormatter.Compact(obj("id" -> num(id), "method" -> str(method), "params" -> params)), true)
    Task(answer.get(60, java.util.concurrent.TimeUnit.SECONDS))
  }

  /** A command's result; a refusal fails. */
  def send(method: String, params: Json = obj()): Task[Json] = call(method, params).map { answer =>
    answer.get("error").foreach(e => throw new RuntimeException(method + " refused: " + JsonFormatter.Compact(e)))
    answer("result")
  }

  /** `body` run in the page as a function's: `{ result: { type, value } }`, as RoboBrowser's `eval` answers. */
  def eval(body: String): Task[Json] = send("Runtime.evaluate", obj(
    "expression" -> str("(function() { " + body + " })()"), "returnByValue" -> bool(true)))

  /** `body`'s value. */
  def value(body: String): Task[Json] = eval(body).map(_("result").get("value").getOrElse(Null))

  /** `source` run in every page loaded from now on, before its own scripts. */
  def addScript(source: String): Task[Unit] =
    call("Page.addScriptToEvaluateOnNewDocument", obj("source" -> str(source))).flatMap { answer =>
      if (answer.get("error").isEmpty) Task.unit
      else send("Page.addScriptToEvaluateOnLoad", obj("scriptSource" -> str(source))).unit
    }

  /** `text` typed into what has the page's focus, as an input method commits it; one character at a time where the
    * browser has no `Input.insertText` (Chromium 63). */
  def insertText(text: String): Task[Unit] = call("Input.insertText", obj("text" -> str(text))).flatMap { answer =>
    if (answer.get("error").isEmpty) Task.unit
    else text.map(c => send("Input.dispatchKeyEvent", obj("type" -> str("char"), "text" -> str(c.toString),
      "unmodifiedText" -> str(c.toString))).unit).foldLeft(Task.unit)((a, b) => a.flatMap(_ => b))
  }

  /** The page shown `width` by `height` CSS pixels, at `ratio` device pixels to each: the Emulation domain's, or
    * before it (Chromium 39) the Page domain's. */
  def size(width: Int, height: Int, ratio: Double = 1.0): Task[Unit] = call("Emulation.setDeviceMetricsOverride", obj(
    "width" -> num(width), "height" -> num(height), "deviceScaleFactor" -> num(ratio), "mobile" -> bool(false),
    "fitWindow" -> bool(false))).flatMap { answer =>
    if (answer.get("error").isEmpty) Task.unit
    else send("Page.setDeviceMetricsOverride", obj("width" -> num(width), "height" -> num(height),
      "deviceScaleFactor" -> num(ratio), "mobile" -> bool(false), "fitWindow" -> bool(false))).unit
  }

  /** `url` loaded, once its document has loaded. */
  def navigate(url: String): Task[Unit] = send("Page.navigate", obj("url" -> str(url))).flatMap(_ => loaded(200))

  private def loaded(left: Int): Task[Unit] = Task.sleep(100.millis).flatMap { _ =>
    value("return document.readyState + ' ' + location.href").flatMap { state =>
      if (state.asString.startsWith("complete") && !state.asString.contains("about:blank")) Task.unit
      else if (left == 0) Task.error(new RuntimeException("the page did not load"))
      else loaded(left - 1)
    }
  }

  /** The page as a PNG at `to`. */
  def screenshot(to: Path): Task[Unit] = send("Page.captureScreenshot").map { r =>
    Files.write(to, java.util.Base64.getDecoder.decode(r("data").asString))
  }.unit

  /** The page as a picture, in the screen's pixels. */
  def picture(): Task[java.awt.image.BufferedImage] = send("Page.captureScreenshot").map { r =>
    javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder.decode(r("data").asString)))
  }

  // the browser ended as the checker's process ends however it ends short of SIGKILL (a check's `sys.exit` inside
  // `around`, whose `guarantee` then never runs; a timeout's SIGTERM), where it was started here
  private val ending: Option[Thread] = process.map { _ =>
    val t = new Thread(() => close(), "everyui-devtools-end")
    Runtime.getRuntime.addShutdownHook(t)
    t
  }

  /** The browser ended and its profile removed, where it was started here; else the socket closed. */
  def close(): Unit = {
    ending.foreach(t => if (Thread.currentThread() ne t) {
      try Runtime.getRuntime.removeShutdownHook(t) catch { case _: IllegalStateException => () }
    })
    try socket.abort() catch { case _: Throwable => () }
    process.foreach { process =>
      process.descendants().forEach(p => { p.destroy(); () })
      process.destroy()
      if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
      process.descendants().forEach(p => { p.destroyForcibly(); () })
      // (its watcher let go: `DevTools.watched`)
      try process.getOutputStream.close() catch { case _: Throwable => () }
    }
    profile.foreach { dir =>
      try Files.walk(dir).sorted(java.util.Comparator.reverseOrder()).forEach(p => Files.deleteIfExists(p))
      catch { case _: Throwable => () }
    }
  }
}

object DevTools {
  /** `read` again every 100 ms until `ok` holds of what it reads, for at most `seconds`: what it last read either way.
    * A check waits for the state it looks for rather than a fixed time, so a loaded machine slows it but never fails
    * it; it fails only where the state never comes. */
  def until[A](read: Task[A], seconds: Double = 10.0)(ok: A => Boolean): Task[A] = Task.defer {
    val deadline = System.nanoTime() + (seconds * 1e9).toLong
    def look: Task[A] = read.flatMap { a =>
      if (ok(a) || System.nanoTime() > deadline) Task.pure(a) else Task.sleep(100.millis).flatMap(_ => look)
    }
    look
  }

  /** The Chrome found on the path, where none is named. */
  def defaultChrome: String = {
    val path = sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).toList
    List("google-chrome", "google-chrome-stable", "chromium", "chromium-browser")
      .find(n => path.exists(d => Files.isExecutable(Path.of(d, n)))).getOrElse("google-chrome")
  }

  /** The major version `binary --version` names ("Chromium 53.0.2785.0" is 53). */
  def majorOf(binary: String): Int = {
    val p = new ProcessBuilder(binary, "--version").redirectErrorStream(true).start()
    val said = new String(p.getInputStream.readAllBytes())
    p.waitFor()
    """(\d+)\.\d+\.\d+""".r.findFirstMatchIn(said).map(_.group(1).toInt)
      .getOrElse(sys.error("not a Chrome: " + binary + " --version said " + said.trim))
  }

  /** `f` with `binary` started (its user agent `agent`, where one is given), its page's console and runtime on, and the
    * browser closed after, however `f` ends. An engine with no headless mode draws without its GPU process unless
    * `gpu`, as a TV draws (Chromium 38 without it draws a picture's rounded clip square). `flags` are the browser's
    * besides (its fake camera and microphone: CallDevicesCheck), and `env` what its environment has in place of the
    * check's own (no bus or sound server of the desktop's). */
  def around[A](binary: String, agent: Option[String] = None, gpu: Boolean = false, flags: List[String] = Nil,
                env: Map[String, String] = Map.empty)(f: DevTools => Task[A]): Task[A] =
    Task(start(binary, agent, gpu, flags, env)).flatMap(tools => Task.defer(f(tools)).guarantee(Task(tools.close())))

  /** `f` with a browser already running driven where it is (a TV's: `http://<tv>:9998` on webOS 3, its inspector on),
    * its first page's console (replayed from the page's start, so nothing is lost by coming late) and runtime on, and
    * only the socket closed after. `address` is the inspector's (`http://host:port`, its first page taken) or a page's
    * own `ws://` endpoint; its major version is read from `/json/version` where it says, else `major`. */
  def attached[A](address: String, major: Int = 38)(f: DevTools => Task[A]): Task[A] =
    Task(attach(address, major)).flatMap(tools => Task.defer(f(tools)).guarantee(Task(tools.close())))

  /** A browser already running, driven where it is (`attached`); its socket closed by `close`. */
  def attach(address: String, major: Int = 38): DevTools = {
    val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    val base = address.stripSuffix("/")
    if (base.startsWith("ws")) connect(client, base, major, None, None)
    else {
      val said = try {
        val r = client.send(HttpRequest.newBuilder(URI.create(base + "/json/version")).build(),
          HttpResponse.BodyHandlers.ofString())
        val version = JsonParser(r.body())
        List("Browser", "User-Agent").flatMap(version.get).map(_.asString).flatMap(s =>
          """Chrome/(\d+)""".r.findFirstMatchIn(s).map(_.group(1).toInt)).headOption
      } catch { case _: Throwable => None }
      connect(client, page(client, base, 100), said.getOrElse(major), None, None)
    }
  }

  /** A browser's command started through a shell that becomes it (`exec`: the process started is the browser) and leaves
    * a watcher on the pipe of its standard input: once the pipe closes (`close`, or the kernel as the checker's process
    * dies, SIGKILL among it, where no hook runs) it stops the browser where it is still there (its pid still a Chrome's)
    * and removes `profile`. As the build's QtXvfb.command keeps Xvfb from outliving its starter. */
  def watched(profile: String): List[String] = List("sh", "-c",
    "exec 3<&0; (read -r _ <&3; case \"$(cat /proc/$$/comm 2>/dev/null)\" in chrom*|headless*) kill $$; sleep 3; " +
      "case \"$(cat /proc/$$/comm 2>/dev/null)\" in chrom*|headless*) kill -9 $$;; esac;; esac; rm -rf \"$0\") " +
      ">/dev/null 2>&1 </dev/null & exec \"$@\" </dev/null 3<&-", profile)

  private def start(binary: String, agent: Option[String], gpu: Boolean, extra: List[String],
                    env: Map[String, String]): DevTools = {
    val major = majorOf(binary)
    val port = { val s = new ServerSocket(0); try s.getLocalPort finally s.close() }
    val profile = Files.createTempDirectory("everyui-chrome-")
    val flags = List("--remote-debugging-port=" + port, "--user-data-dir=" + profile, "--no-first-run",
      "--no-default-browser-check", "--password-store=basic", "--no-sandbox", "--mute-audio",
      "--disable-background-timer-throttling", "--disable-renderer-backgrounding", "--window-size=1920,1080",
      "--window-position=0,0") ++
      // an engine with no headless mode draws through its GPU process on Xvfb, which now and then stopped the page
      // answering anything (Chromium 38: about one run in two hung on some demo for good); with it off none did in
      // ten. On (`gpu`) for a page or two only, where a picture of what a TV draws needs it
      (if (major >= 59) List("--headless=new", "--hide-scrollbars")
       else if (gpu) List("--ignore-gpu-blacklist") else List("--disable-gpu")) ++
      agent.map("--user-agent=" + _).toList ++ extra
    val builder = new ProcessBuilder((watched(profile.toString) ++ ((binary :: flags) :+ "about:blank"))*).redirectErrorStream(true)
      .redirectOutput(ProcessBuilder.Redirect.DISCARD)
    builder.environment().remove("WAYLAND_DISPLAY")
    env.foreach { case (k, v) => builder.environment().put(k, v) }
    val process = builder.start()
    try {
      // (HTTP/1.1 alone: an old browser's endpoint answers no upgrade to HTTP/2)
      val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
      connect(client, page(client, "http://127.0.0.1:" + port, 100), major, Some(process), Some(profile))
    }
    catch {
      case e: Throwable =>
        process.destroyForcibly()
        throw e
    }
  }

  // the page at `endpoint` driven: its runtime and page on, and its console where the runtime does not say it
  private def connect(client: HttpClient, endpoint: String, major: Int, process: Option[Process],
                      profile: Option[Path]): DevTools = {
    val tools = new Array[DevTools](1)
    val text = new StringBuilder
    val listener = new WebSocket.Listener {
      override def onText(ws: WebSocket, data: CharSequence, last: Boolean): CompletionStage[?] = {
        text.append(data)
        if (last) {
          val whole = text.toString
          text.clear()
          tools(0).heard(JsonParser(whole))
        }
        ws.request(1)
        null
      }
    }
    val socket = client.newWebSocketBuilder().buildAsync(URI.create(endpoint), listener).get()
    tools(0) = new DevTools(process, profile, major, socket)
    val t = tools(0)
    List("Runtime.enable", "Page.enable").foreach(m => t.send(m).sync())
    if (major < 54) t.send("Console.enable").sync()
    t
  }

  // the first page's own endpoint at the inspector `base`, once it lists one
  private def page(client: HttpClient, base: String, left: Int): String = {
    val listed = try {
      val r = client.send(HttpRequest.newBuilder(URI.create(base + "/json")).build(),
        HttpResponse.BodyHandlers.ofString())
      JsonParser(r.body()).asVector.find(t => t("type").asString == "page").flatMap(_.get("webSocketDebuggerUrl"))
        .map(_.asString)
    } catch { case _: Throwable => None }
    listed.getOrElse {
      if (left == 0) sys.error("the browser opened no page to drive (" + base + ")")
      Thread.sleep(100)
      page(client, base, left - 1)
    }
  }
}
