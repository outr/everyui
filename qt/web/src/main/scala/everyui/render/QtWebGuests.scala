package everyui.render

import everyui.component.{EmbedGuest, EmbedSite}
import everyui.qt.{Host, Ids}

import scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** Web guests on Qt WebEngine (everyui_qt_web.cpp), found by name (`WebGuest`): a QWebEngineView filling each embed's
  * node, its site's files the app's own resources (embedded in the binary), served under a scheme of its own. */
@EnableReflectiveInstantiation
class QtWebGuests extends WebGuests {
  def prepare(): Unit = WebAbi.eui_web_prepare()

  def make(node: RenderNode, name: String, site: EmbedSite): WebGuest = {
    QtWebGuests.serve(site)
    new QtWebGuest(node, name, site)
  }
}

object QtWebGuests {
  private val sites = scala.collection.mutable.Map.empty[String, EmbedSite]
  private var serving = false

  /** `site`'s files answered as its page asks for them: everyui-embed://<site>/<path>, from the resources. */
  def serve(site: EmbedSite): Unit = {
    sites(site.name) = site
    if (!serving) {
      serving = true
      Host.onWindow(Ids.WebRequest, (job, _, url) => answer(job.toLong, url))
    }
  }

  private def answer(job: Long, url: String): Unit = {
    val rest = url.stripPrefix("everyui-embed://").takeWhile(c => c != '?' && c != '#')
    val slash = rest.indexOf('/')
    val (name, path) = if (slash < 0) (rest, "") else (rest.substring(0, slash), rest.substring(slash + 1))
    sites.get(name).filter(_ => !path.contains("..")).flatMap { site =>
      if (path == "everyui-embed.js") Some(EmbedGuest.script.getBytes("UTF-8"))
      else Option(getClass.getResourceAsStream("/" + site.resolve(path))).map(in => try in.readAllBytes() finally in.close())
    }.foreach { bytes =>
      val data = if (bytes.isEmpty) Array[Byte](0) else bytes
      Zone.acquire { implicit z => WebAbi.eui_web_reply(job, data.at(0), bytes.length.toCSize, toCString(mime(path))) }
    }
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
