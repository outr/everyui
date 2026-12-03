package everyui.render

import everyui.component.{EmbedGuest, EmbedSite}
import everyui.qt.{Host, Ids}

/** Web guests on Qt WebEngine (everyui_qt_web.cpp), found by name (`WebGuest`): a QWebEngineView filling each embed's
  * node, its site's files the app's own resources (embedded in the binary), served under a scheme of its own. */
class QtWebGuests extends WebGuests {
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
}

object QtWebGuests {
  private val sites = scala.collection.mutable.Map.empty[String, EmbedSite]
  private var serving = false
  private var calls = false

  /** The call's page and its files (QtCalls): everyui-embed://everyui-call/<file>, from everyui-qt-web/call/ in the
    * resources (call.html, call.js, tile.html, and LiveKit's client, project/LiveKitAssets.scala). */
  def serveCalls(): Unit = if (!calls) {
    calls = true
    serve()
  }

  /** The call's site's name. */
  val Call = "everyui-call"

  /** `site`'s files answered as its page asks for them: everyui-embed://<site>/<path>, from the resources. The first
    * of them are read ahead (`warm`) as the first embed of the site is made. */
  def serve(site: EmbedSite): Unit = {
    sites(site.name) = site
    serve()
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

  private def serve(): Unit = if (!serving) {
    serving = true
    Host.onWindow(Ids.WebRequest, (job, _, url) => answer(job.toLong, url))
  }

  /** Whether a site's first files are read ahead as its first embed is made (on unless turned off: a check measures the
    * difference). */
  var readAhead: Boolean = true

  /** Seconds the files read ahead for a site are kept for its page to ask for. */
  var warmFor: Double = 60.0

  // A site's first files read off the drawing thread as its first embed is made, before its web view is (and Qt
  // WebEngine with it, which starts with the first view): its page, what the page names (`src`, `href`), the site's
  // `warm`, and the modules a script read ahead names as it defines itself (an AMD `define` of Monaco's, the editor's
  // own chunks). Each is answered from here once, then let go. Read as the page asked, each waited for its turn on the
  // drawing thread, which answers every request, Monaco's chunks of up to 2.5 MB among them.
  private val warmed = new java.util.concurrent.ConcurrentHashMap[String, Array[Byte]]()
  private val warming = scala.collection.mutable.Set.empty[String]

  private def read(site: EmbedSite, path: String): Option[Array[Byte]] =
    if (path == "everyui-embed.js") Some(EmbedGuest.script.getBytes("UTF-8"))
    else Option(getClass.getResourceAsStream("/" + site.resolve(path))).map(in => try in.readAllBytes() finally in.close())

  private def warm(site: EmbedSite): Unit = {
    def keep(path: String): Option[Array[Byte]] = {
      val key = site.name + "/" + path
      if (path.contains("..") || warmed.containsKey(key)) None
      else read(site, path).map { bytes =>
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

  private def answer(job: Long, url: String): Unit = {
    val rest = url.stripPrefix("everyui-embed://").takeWhile(c => c != '?' && c != '#')
    val slash = rest.indexOf('/')
    val (name, path) = if (slash < 0) (rest, "") else (rest.substring(0, slash), rest.substring(slash + 1))
    val call = if (name != Call || !calls || path.contains("..") || path.contains("/")) None
      else resource("/everyui-qt-web/call/" + path)
    call.orElse(sites.get(name).filter(_ => !path.contains("..")).flatMap { site =>
      Option(warmed.remove(site.name + "/" + path)).orElse(read(site, path))
    }).foreach { bytes =>
      val data = if (bytes.isEmpty) Array[Byte](0) else bytes
      WebAbi.eui_web_reply(job, data, bytes.length, mime(path))
    }
  }

  private def resource(path: String): Option[Array[Byte]] =
    Option(getClass.getResourceAsStream(path)).map(in => try in.readAllBytes() finally in.close())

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
