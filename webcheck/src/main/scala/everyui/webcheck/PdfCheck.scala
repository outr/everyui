package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import fabric.*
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
  * word selected from pdf.js's text content, and marked. And on five pages (`pages=5`), as a file viewer's tab has a
  * bare PdfView: the wheel (a WheelEvent dispatched on the pages) moves them by its turn, goes on to the second page,
  * said in the bar, and stops at the last; a click focuses it and the keys move it (an arrow a step, Page Down, End,
  * Home); a finger's drag moves the pages with it. And that pdf.js was not loaded before a PDF was opened.
  * Exits 1 where a check fails.
  *
  *   PdfCheck <page dir> [--chrome <binary>]
  */
object PdfCheck extends RapidApp {
  private val usage = "usage: PdfCheck <page dir> [--chrome <binary>]"
  private val colours = List(0xe61a1a, 0x1ab333, 0x1a33e6, 0xe6b31a, 0x991ab3)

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
    // Scrolling a sample of five pages (`pages=5`), fitted to the width: 4.14 units to a point, each page 1242 high and
    // 1254 from the next, 6290 in all against a view 556 high (64 to 620 on the screen), so it goes as far as 5734;
    // the first page's square from 163 down at the top, the fifth's foot at 107 at the end.
    // where the square of colour `rgb` starts and ends down the column at x 450, within the pages' view
    def edges(i: java.awt.image.BufferedImage, rgb: Int): Option[(Int, Int)] = {
      val ys = (64 until 620).filter(y => close(i.getRGB(450, y), rgb, 40))
      if (ys.isEmpty) None else Some((ys.head, ys.last))
    }
    // the square's edges once they are not `was` (the pages moved and were drawn there), or as they are after a while
    def moved(shot: () => Task[java.awt.image.BufferedImage], rgb: Int, was: Option[(Int, Int)]): Task[Option[(Int, Int)]] =
      DevTools.until(shot().map(i => edges(i, rgb)), 10.0)(e => e.nonEmpty && e != was)
    // a turn of the wheel dispatched on what is under the middle of the pages (a WheelEvent, as the browser's own
    // reaches the view: an extension's synthetic wheel misses it), and a moment for it
    def wheel(b: DevTools, dy: Double): Task[Unit] = b.value("var el = document.elementFromPoint(450, 300); " +
      "el.dispatchEvent(new WheelEvent('wheel', { deltaY: " + dy.toString + ", deltaMode: 0, clientX: 450, " +
      "clientY: 300, bubbles: true, cancelable: true })); return el.tagName").flatMap(_ => Task.sleep(150.millis))
    def wheels(b: DevTools, dy: Double, times: Int): Task[Unit] =
      (1 to times).foldLeft(Task.unit)((t, _) => t.flatMap(_ => wheel(b, dy)))
    // whether the page label says `words` ("2 of 5"), as the bar along the top shows it
    def says(b: DevTools, words: String): Task[Boolean] =
      DevTools.until(b.value("return document.body.innerText").map(_.toString), 10.0)(_.contains(words))
        .map(_.contains(words))
    def key(b: DevTools, name: String, code: Int): Task[Unit] = for {
      _ <- b.send("Input.dispatchKeyEvent", obj("type" -> str("rawKeyDown"), "key" -> str(name), "code" -> str(name),
        "windowsVirtualKeyCode" -> num(code)))
      _ <- b.send("Input.dispatchKeyEvent", obj("type" -> str("keyUp"), "key" -> str(name), "code" -> str(name),
        "windowsVirtualKeyCode" -> num(code)))
      _ <- Task.sleep(300.millis)
    } yield ()
    def mouse(b: DevTools, kind: String, x: Double, y: Double): Task[Unit] =
      b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
        "button" -> str(if (kind == "mouseMoved") "none" else "left"), "clickCount" -> num(1),
        "buttons" -> num(if (kind == "mousePressed") 1 else 0))).unit
    def touch(b: DevTools, kind: String, points: List[(Double, Double)]): Task[Unit] =
      b.send("Input.dispatchTouchEvent", obj("type" -> str(kind), "touchPoints" -> Arr(points.zipWithIndex
        .map { case ((x, y), i) => obj("x" -> num(x), "y" -> num(y), "id" -> num(i)) }.toVector))).unit
    // five pages, opened in a browser with touch (a finger's drag) or without, and the first page drawn
    def five(touched: Boolean)(f: (DevTools, () => Task[java.awt.image.BufferedImage]) => Task[Unit]): Task[Unit] =
      DevTools.around(chrome) { browser =>
        for {
          _ <- browser.size(900, 640)
          _ <- if (!touched) Task.unit else browser.call("Emulation.setTouchEmulationEnabled",
            obj("enabled" -> bool(true), "maxTouchPoints" -> num(5))).unit
          _ <- browser.navigate(origin + "/index.html?demo=pdf&pages=5&unfocused=1")
          _ <- logged(browser, "pdf pages 5")
          _ <- shows(() => browser.picture(), 450, 300, colours.head)
          _ <- f(browser, () => browser.picture())
        } yield ()
      }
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
      },
      // the wheel over the pages: they move by the turn, the page said goes on with them, and they stop at the last
      five(touched = false) { (b, shot) =>
        for {
          top <- shot().map(i => edges(i, colours.head))
          _ <- wheel(b, 60.0)
          turned <- moved(shot, colours.head, top)
          _ <- wheels(b, 400.0, 4)
          second <- logged(b, "pdf page 1", 10.0)
          secondSaid <- says(b, "2 of 5")
          _ <- wheels(b, 400.0, 20)
          last <- logged(b, "pdf page 4", 10.0)
          lastSaid <- says(b, "5 of 5")
          foot <- DevTools.until(shot().map(i => edges(i, colours(4))), 30.0)(_.exists(_._2 > 100))
          _ <- wheels(b, 400.0, 2)
          _ <- Task.sleep(500.millis)
          still <- shot().map(i => edges(i, colours(4)))
        } yield {
          check("the wheel moves the pages by its turn (" + top.toString + " to " + turned.toString + ")",
            top.exists(_._1 >= 160) && top.zip(turned).exists { case (a, z) => math.abs(a._1 - z._1 - 60) <= 3 })
          check("the wheel goes on to the second page, and says so", second && secondSaid)
          check("the wheel stops at the last page, its foot at the view's (" + foot.toString + ", " + still.toString +
            ")", last && lastSaid && foot.exists(f => math.abs(f._2 - 107) <= 4) && still == foot)
          ()
        }
      },
      // the keys, once a click on the pages has given it the focus: an arrow a step, Page Down most of a view, End the
      // last page and Home the first
      five(touched = false) { (b, shot) =>
        for {
          _ <- mouse(b, "mouseMoved", 450.0, 300.0)
          _ <- mouse(b, "mousePressed", 450.0, 300.0)
          _ <- mouse(b, "mouseReleased", 450.0, 300.0)
          _ <- Task.sleep(300.millis)
          top <- shot().map(i => edges(i, colours.head))
          _ <- key(b, "ArrowDown", 40)
          stepped <- moved(shot, colours.head, top)
          _ <- key(b, "PageDown", 34)
          _ <- key(b, "PageDown", 34)
          _ <- key(b, "PageDown", 34)
          paged <- says(b, "2 of 5")
          _ <- key(b, "End", 35)
          ended <- says(b, "5 of 5")
          _ <- key(b, "Home", 36)
          home <- says(b, "1 of 5")
        } yield {
          check("a click focuses it, and an arrow moves the pages a step (" + top.toString + " to " + stepped.toString +
            ")", top.zip(stepped).exists { case (a, z) => math.abs(a._1 - z._1 - 48) <= 3 })
          check("Page Down goes on to the second page, End to the last and Home to the first", paged && ended && home)
          ()
        }
      },
      // a finger's drag up the pages moves them with it
      five(touched = true) { (b, shot) =>
        for {
          top <- shot().map(i => edges(i, colours.head))
          _ <- touch(b, "touchStart", List((450.0, 400.0)))
          _ <- (1 to 12).foldLeft(Task.unit)((t, i) => t.flatMap(_ =>
            touch(b, "touchMove", List((450.0, 400.0 - i * 80.0 / 12.0))).flatMap(_ => Task.sleep(30.millis))))
          _ <- Task.sleep(200.millis)
          _ <- touch(b, "touchEnd", Nil)
          dragged <- moved(shot, colours.head, top)
        } yield {
          check("a finger's drag moves the pages with it (" + top.toString + " to " + dragged.toString + ")",
            top.zip(dragged).exists { case (a, z) => math.abs(a._1 - z._1 - 80) <= 8 })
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
