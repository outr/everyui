package everyui.render

import everyui.component.{EmbedGuest, EmbedSite}
import everyui.qt.{Host, Ids}

/** Web guests on Qt WebEngine (everyui_qt_web.cpp), found by name (`WebGuest`): a QWebEngineView filling each embed's
  * node, its site's files the app's own resources (embedded in the binary), served under a scheme of its own. */
class QtWebGuests extends WebGuests {
  // (heard before any guest or page starts the engine and its scheme, so every request it hands on is answered)
  QtWebGuests.listen()

  def prepare(): Unit = everyui.qt.Abi.eui_share_gl()

  def calls: CallHost = QtCalls

  def make(node: RenderNode, name: String, site: EmbedSite): WebGuest = {
    QtWebGuests.serve(site)
    new QtWebGuest(node, name, site)
  }

  def page(node: RenderNode, bridge: String): WebPage = new QtWebPage(node, bridge)

  def plays(contentType: String): Boolean = WebAbi.eui_web_plays(contentType) != 0
  def preparePlays(): Unit = WebAbi.eui_web_prepare_plays()
  def playsKnown(): Boolean = WebAbi.eui_web_plays_known() != 0
  def warm(): Unit = WebAbi.eui_web_warm()
}

object QtWebGuests {
  private val sites = scala.collection.mutable.Map.empty[String, EmbedSite]
  private var listening = false
  private var calls = false

  private def listen(): Unit = if (!listening) {
    listening = true
    readers.execute(() => ())   // (its threads started now, not as the first file is asked for)
    Host.onWindow(Ids.WebRequest, (job, _, url) => answer(job.toLong, url))
  }

  /** The call's page and its files (QtCalls): everyui-embed://everyui-call/<file>, from everyui-qt-web/call/ in the
    * resources (call.html, call.js, tile.html, and LiveKit's client, project/LiveKitAssets.scala). */
  def serveCalls(): Unit = if (!calls) {
    calls = true
    listen()
  }

  /** The call's site's name. */
  val Call = "everyui-call"

  /** `site`'s files answered as its page asks for them: everyui-embed://<site>/<path>, from the resources. The first
    * of them are read ahead (`warm`) as the first embed of the site is made. */
  def serve(site: EmbedSite): Unit = {
    listen()
    sites(site.name) = site
    if (readAhead && !warming.contains(site.name)) {
      warming += site.name
      Platform.offThread(() => warm(site))
      // what its page never asked for (an embed made and never shown) let go
      Platform.after(QtWebGuests.warmFor, () => {
        val prefix = site.name + "/"
        val keys = warmed.keySet.iterator
        while (keys.hasNext) if (keys.next().startsWith(prefix)) keys.remove()
      })
    }
  }

  /** Whether a site's first files are read ahead as its first embed is made (on unless turned off: a check measures the
    * difference). */
  var readAhead: Boolean = true

  /** Seconds the files read ahead for a site are kept for its page to ask for. */
  var warmFor: Double = 60.0

  // A site's first files read off the drawing thread as its first embed is made, before its web view is (and Qt
  // WebEngine with it, which starts with the first view): its page, what the page names (`src`, `href`), the site's
  // `warm`, and the modules a script read ahead names as it defines itself (an AMD `define` of Monaco's, the editor's
  // own chunks). Each is answered from here once, then let go, at once as the page asks; anything else is read as it
  // asks, by `readers`.
  private val warmed = new java.util.concurrent.ConcurrentHashMap[String, Array[Byte]]()
  private val warming = scala.collection.mutable.Set.empty[String]

  // (`ask`: asked for by a page, and logged where it is missing; a read ahead guesses, and a guess not there is not)
  private def read(site: EmbedSite, path: String, ask: Boolean = true): Option[Array[Byte]] = {
    if (Platform.onDrawingThread()) readThere.incrementAndGet()
    if (path == "everyui-embed.js") Some(EmbedGuest.script.getBytes("UTF-8"))
    else resource("/" + site.resolve(path), ask)
  }

  // The resources asked for and not among the program's, each logged once (a page asks for its files again as it
  // reloads, and each embed of a site asks for the same).
  private val missed = new java.util.concurrent.ConcurrentHashMap[String, java.lang.Boolean]()

  /** What carries a resource of EveryUI's own, by where it is under the resources: an embed's files are in its
    * artifact's main jar (its sources jar carries only its Scala). */
  private[render] def carrier(resource: String): String = {
    val r = resource.stripPrefix("/")
    if (r.startsWith("everyui-monaco/")) "everyui-monaco-qt (Scala Native) or everyui-monaco-qt-jvm (JVM)"
    else if (r.startsWith("everyui-terminal/")) "everyui-terminal-qt (Scala Native) or everyui-terminal-qt-jvm (JVM)"
    else if (r.startsWith("everyui-qt-web/")) "everyui-qt-web (Scala Native) or everyui-qt-jvm-web (JVM)"
    else "the artifact that carries the embed's files"
  }

  /** `resource` not among the program's resources, logged the first time it is asked for: which, and what carries it. */
  private def missing(resource: String): Unit = if (missed.putIfAbsent(resource, java.lang.Boolean.TRUE) == null) {
    Platform.log("ERROR an embed's file is not among the program's resources: " + resource + " (it comes in the main " +
      "jar of " + carrier(resource) + ", as a resource; a sources jar has none of an embed's files)")
  }

  /** What a guest shows in place of its page where the page is not among the program's resources, rather than the
    * web engine's own error: which file, and what carries it. */
  private[render] def missingPage(resource: String): Array[Byte] = {
    def esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    ("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;height:100%;background:#1e1e1e;" +
      "color:#ddd;font:14px sans-serif}body{display:flex;align-items:center;justify-content:center}div{max-width:36em;" +
      "padding:1em;text-align:center}code{color:#fff}</style></head><body><div><p>This view's files are missing from " +
      "the program.</p><p><code>" + esc(resource.stripPrefix("/")) + "</code> is not among its resources; it comes in " +
      "the main jar of " + esc(carrier(resource)) + ".</p></div></body></html>").getBytes("UTF-8")
  }

  private def warm(site: EmbedSite): Unit = {
    def keep(path: String): Option[Array[Byte]] = {
      val key = site.name + "/" + path
      if (path.contains("..") || warmed.containsKey(key)) None
      else read(site, path, ask = false).map { bytes =>
        warmed.put(key, bytes)
        bytes
      }
    }
    val page = keep(site.page)
    val named = page.toList.flatMap(p => QtWebGuests.named(new String(p, "UTF-8")))
    val first = (named ++ site.warm).map(_.takeWhile(c => c != '?' && c != '#')).distinct
    first.foreach { path =>
      keep(path).filter(_ => path.endsWith(".js")).foreach { script =>
        QtWebGuests.defines(path, new String(script, "UTF-8")).foreach(keep)
      }
    }
  }

  /** The files an HTML page names beside it (`src="..."`, `href="..."`), not another site's. */
  private[render] def named(html: String): List[String] =
    "(?:src|href)=\"([^\"]+)\"".r.findAllMatchIn(html).map(_.group(1))
      .filterNot(u => u.contains(":") || u.startsWith("/") || u.startsWith("#")).toList

  /** The modules the script at `path` names as it defines itself (`define("name", ["../a", "./b"], ...)`), as files
    * beside it: those it names relatively, the rest being the loader's own. */
  private[render] def defines(path: String, script: String): List[String] = {
    val at = script.indexOf("define(")
    if (at < 0 || at > 256) Nil
    else {
      val open = script.indexOf('[', at)
      val close = if (open < 0) -1 else script.indexOf(']', open)
      if (open < 0 || close < 0) Nil
      else {
        val dir = path.split('/').toList.dropRight(1)
        script.substring(open + 1, close).split(',').toList.map(_.trim.stripPrefix("\"").stripSuffix("\""))
          .filter(d => d.startsWith("./") || d.startsWith("../")).map { d =>
            var parts = dir
            d.split('/').toList.foreach { p =>
              if (p == "..") parts = parts.dropRight(1) else if (p != ".") parts = parts :+ p
            }
            parts.mkString("/") + ".js"
          }
      }
    }
  }

  // The files the pages ask for read off the drawing thread, a few at once (Monaco asks for its chunks together): a
  // request is heard there (Qt WebEngine asks on it), and answered by one of these: a file read ahead from what was read,
  // one not read read first, the reply posted to the drawing thread (everyui_qt_web.cpp), so the app's frames never wait
  // on a read or a copy, Monaco's chunks of up to 2.5 MB among them.
  private lazy val readers: java.util.concurrent.ExecutorService = {
    val count = new java.util.concurrent.atomic.AtomicInteger(0)
    java.util.concurrent.Executors.newFixedThreadPool(3, r => {
      val name = "everyui-serve-" + count.incrementAndGet().toString
      val thread = new Thread(() => { everyui.qt.Os.nameThread(name); r.run() }, name)
      thread.setDaemon(true)
      thread
    })
  }

  private var asked = 0
  private var askedNanos = 0L
  private var askedLongest = 0L
  private var askedCpuNanos = 0L
  private var askedCpuLongest = 0L
  private var cpuCounted = true

  private val readThere = new java.util.concurrent.atomic.AtomicInteger(0)

  /** What hearing and answering the guests' files has cost the drawing thread so far: `<files> <ms all together> <ms
    * the longest> <files read on it> <CPU µs all together> <CPU µs the longest>` (a check logs it). The first two times
    * are the clock's, which counts a spell the machine kept the thread from a core; the last two are the thread's own
    * running (Os.threadCpuNs), what serving costs it whatever the machine's load (-1 where the system counts none). */
  def served: String =
    asked.toString + " " + (askedNanos / 1000000L).toString + " " + (askedLongest / 1000000L).toString + " " +
      readThere.get.toString + " " +
      (if (cpuCounted) (askedCpuNanos / 1000L).toString + " " + (askedCpuLongest / 1000L).toString else "-1 -1")

  private def answer(job: Long, url: String): Unit = {
    val began = System.nanoTime()
    val beganCpu = everyui.qt.Os.threadCpuNs()
    val rest = url.stripPrefix("everyui-embed://").takeWhile(c => c != '?' && c != '#')
    val slash = rest.indexOf('/')
    val (name, path) = if (slash < 0) (rest, "") else (rest.substring(0, slash), rest.substring(slash + 1))
    // (answered whatever happens: a request left unanswered holds its page)
    def offThread(load: () => Option[Array[Byte]]): Unit = readers.execute(() => {
      var bytes: Option[Array[Byte]] = None
      try bytes = load()
      catch { case t: Throwable => Platform.logError("Reading " + url, t) }
      finally reply(job, bytes, path)
    })
    if (name == Call && calls) {
      if (path.contains("..") || path.contains("/")) reply(job, None, path)
      else offThread(() => resource("/everyui-qt-web/call/" + path))
    }
    else sites.get(name).filter(_ => !path.contains("..")) match {
      case Some(site) =>
        // (one read ahead answered by a reader as well: the answer's copy into the engine's memory, up to 2.5 MB written
        // into pages new to the process, twice on the JVM, was nearly all of what serving cost the drawing thread, 1 to 3
        // ms of its CPU, and once 23 at a load of 30, where faulting new pages in costs more; the reply is posted back to
        // it, the bytes shared, not copied)
        val ahead = warmed.remove(site.name + "/" + path)
        if (ahead != null) offThread(() => Some(ahead))
        // (its page missing, a page saying so in its place: `missingPage`)
        else offThread(() => read(site, path).orElse(
          if (path == site.page.stripPrefix("/")) Some(missingPage("/" + site.resolve(path))) else None))
      case None => reply(job, None, path)
    }
    val took = System.nanoTime() - began
    asked += 1
    askedNanos += took
    if (took > askedLongest) askedLongest = took
    if (beganCpu < 0L) cpuCounted = false
    else {
      val cpu = everyui.qt.Os.threadCpuNs() - beganCpu
      askedCpuNanos += cpu
      if (cpu > askedCpuLongest) askedCpuLongest = cpu
    }
  }

  // the job's file, or none (not found), from any thread
  private def reply(job: Long, bytes: Option[Array[Byte]], path: String): Unit = bytes match {
    case Some(b) => WebAbi.eui_web_reply(job, if (b.isEmpty) Array[Byte](0) else b, b.length, mime(path))
    case None => WebAbi.eui_web_reply(job, Array[Byte](0), 0, "")
  }

  // (one not there logged once where it was asked for: `missing`)
  private def resource(path: String, ask: Boolean = true): Option[Array[Byte]] = {
    val found = Option(getClass.getResourceAsStream(path)).map(in => try in.readAllBytes() finally in.close())
    if (found.isEmpty && ask) missing(path)
    found
  }

  private def mime(path: String): String = path.substring(path.lastIndexOf('.') + 1).toLowerCase match {
    case "js" | "mjs" => "text/javascript"
    case "css" => "text/css"
    case "html" | "htm" => "text/html"
    case "json" | "map" => "application/json"
    case "svg" => "image/svg+xml"
    case "png" => "image/png"
    case "ttf" => "font/ttf"
    case "woff" => "font/woff"
    case "woff2" => "font/woff2"
    case "wasm" => "application/wasm"
    case _ => "application/octet-stream"
  }
}
