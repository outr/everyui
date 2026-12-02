package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import rapid.*

import java.net.InetSocketAddress
import java.nio.file.{Files, Path, Paths}
import scala.concurrent.duration.*

/** A PdfView on the web, over pdf.js, in a real (headless, muted) Chrome: the example's `demo=pdf` (the sample PDF,
  * `everyui.app.SamplePdf`, in a PdfView at (20, 20), 860 by 600, its bar 44 high, in a window of 900 by 640), served
  * from `<page dir>` by a server of its own (pdf.js is an ES module, which a `file:` page does not load) with
  * `everyui-pdfjs/` beside it as sbt-everyui's `everyuiWebGuests` puts it. Checks, as the desktop's PdfViewSpec and
  * QtPdfSpec do: the page count; the first page's red square fitted to the width, by its pixels; a zoom of a half, the
  * squares where it puts them and the ground between; the third page gone to; a damaged file said to be one; every
  * word selected from pdf.js's text content, and marked. And that pdf.js was not loaded before a PDF was opened.
  * Exits 1 where a check fails.
  *
  *   PdfCheck <page dir> [--chrome <binary>]
  */
object PdfCheck extends RapidApp {
  private val usage = "usage: PdfCheck <page dir> [--chrome <binary>]"
  private val colours = List(0xe61a1a, 0x1ab333, 0x1a33e6)

  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val dir = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath
    val server = serve(dir)
    val origin = "http://127.0.0.1:" + server.getAddress.getPort.toString
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[pdf] ok " else "[pdf] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    def one(query: String)(f: (DevTools, () => Task[java.awt.image.BufferedImage]) => Task[Unit]): Task[Unit] =
      DevTools.around(chrome) { browser =>
        for {
          _ <- browser.size(900, 640)
          _ <- browser.navigate(origin + "/index.html?" + (if (query.startsWith("demo=")) query else "demo=pdf" + query))
          _ <- f(browser, () => browser.picture())
        } yield ()
      }
    def logged(b: DevTools, words: String, seconds: Double = 30.0): Task[Boolean] =
      DevTools.until(Task(b.lines.toArray.exists(_.toString.contains(words))), seconds)(identity)
    def shows(shot: () => Task[java.awt.image.BufferedImage], x: Int, y: Int, rgb: Int): Task[Boolean] =
      DevTools.until(shot().map(i => close(i.getRGB(x, y), rgb, 40)), 30.0)(identity)
    def count(i: java.awt.image.BufferedImage, rgb: Int, by: Int): Int =
      (for (y <- 0 until i.getHeight; x <- 0 until i.getWidth) yield i.getRGB(x, y)).count(c => close(c, rgb, by))
    val runs = List(
      one("demo=hello") { (b, _) =>
        for {
          _ <- Task.sleep(3.seconds)
          held <- b.value("return String(typeof window.everyuiPdfjs) + ' ' + performance.getEntriesByType('resource')" +
            ".filter(function (e) { return e.name.indexOf('everyui-pdfjs') >= 0 }).length")
        } yield {
          check("no pdf.js in a page that opens no PDF (" + held.toString + ")", held.toString.contains("undefined 0"))
          ()
        }
      },
      one("") { (b, shot) =>
        for {
          pages <- logged(b, "pdf pages 3")
          red <- shows(shot, 450, 300, colours.head)
          i <- shot()
        } yield {
          check("the page count is 3", pages)
          check("the first page's square, fitted to the width", red && count(i, colours.head, 40) > 600 * 400)
          ()
        }
      },
      one("&zoom=0.5") { (_, shot) =>
        for {
          red <- shows(shot, 450, 150, colours.head)
          green <- shows(shot, 450, 360, colours(1))
          i <- shot()
        } yield {
          check("a zoom of a half: the squares where it puts them, the ground beside", red && green &&
            close(i.getRGB(300, 150), 0x525659, 8) && count(i, colours.head, 40) > 90 * 90 && count(i, colours.head, 40) < 120 * 120)
          ()
        }
      },
      one("&page=2") { (b, shot) =>
        for {
          said <- logged(b, "pdf page 2")
          blue <- shows(shot, 450, 300, colours(2))
          i <- shot()
        } yield {
          check("the third page gone to", said && blue && count(i, colours.head, 40) == 0)
          ()
        }
      },
      one("&file=damaged") { (b, shot) =>
        for {
          said <- logged(b, "pdf problem This PDF is damaged and can't be shown.")
          _ <- Task.sleep(500.millis)
          i <- shot()
        } yield {
          check("a damaged file said to be one, no page drawn", said && colours.map(c => count(i, c, 40)).sum == 0)
          ()
        }
      },
      one("&zoom=0.5&select=1") { (b, shot) =>
        for {
          said <- logged(b, "pdf selection EveryUI page 1|Select me 1|EveryUI page 2|Select me 2")
          _ <- Task.sleep(1.second)
          i <- shot()
        } yield {
          check("every word selected from pdf.js's text content, and marked", said && count(i, 0xbbd2ff, 24) > 200)
          ()
        }
      })
    runs.foldLeft(Task.unit)((a, b) => a.flatMap(_ => b)).guarantee(Task(server.stop(0))).map { _ =>
      println(if (failed.isEmpty) "[pdf] all passed" else "[pdf] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }

  // the page's files, an ES module as JavaScript
  private def serve(root: Path): HttpServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/", (x: HttpExchange) => try {
      val rel = java.net.URLDecoder.decode(x.getRequestURI.getPath.stripPrefix("/"), "UTF-8")
      val file = root.resolve(if (rel.isEmpty) "index.html" else rel).normalize()
      if (!file.startsWith(root) || !Files.isRegularFile(file)) x.sendResponseHeaders(404, -1)
      else {
        val bytes = Files.readAllBytes(file)
        val kind = Map("html" -> "text/html", "js" -> "text/javascript", "mjs" -> "text/javascript",
          "wasm" -> "application/wasm", "ttf" -> "font/ttf", "png" -> "image/png", "json" -> "application/json")
          .getOrElse(file.getFileName.toString.split('.').last, "application/octet-stream")
        x.getResponseHeaders.set("Content-Type", kind)
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
    } catch { case _: java.io.IOException => () } finally x.close())
    server.start()
    server
  }
}
