package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.{Files, Paths}

/** The page's picture of itself and a picture picked, in a real (headless, muted) Chrome: the example's
  * `demo=screenshot` (ScreenshotDemo). `Snapshot.window()` answers with a PNG of the window's size that is no blank: the
  * demo's red bar is in it, drawn where the page draws it. A password is in the page's copy of itself only as dots.
  * "Choose a picture", pressed, opens the browser's picker (`Files.pick`), whose file comes back with its type and all
  * its bytes; and a pick no answer ever came to is answered with nothing as the next one opens. Exits 1 where a check
  * fails.
  *
  *   ScreenshotCheck <page dir> [--chrome <binary>]   (sbt webcheck/screenshotCheck)
  */
object ScreenshotCheck extends RapidApp {
  private val usage = "usage: ScreenshotCheck <page dir> [--chrome <binary>]"
  // a PNG 8 by 8, red
  private val picture = "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAFUlEQVQI12N8amnKgA0wMeAAg1MCAA35AWMdRXK4AAAAAElFTkSuQmCC"

  // the picture the demo shows of itself, the last one on the page, read back: its size and how much of it is the bar's
  // red, "" until it is there
  private val shown = "var all = document.querySelectorAll('img'); var i = all[all.length - 1]; " +
    "if (!i || !i.complete || !i.naturalWidth || i.src.indexOf('blob:') !== 0) return ''; " +
    "var c = document.createElement('canvas'); c.width = i.naturalWidth; c.height = i.naturalHeight; " +
    "var g = c.getContext('2d'); g.drawImage(i, 0, 0); var d = g.getImageData(0, 0, c.width, c.height).data; var red = 0; " +
    "for (var p = 0; p < d.length; p += 4) if (Math.abs(d[p] - 229) < 6 && Math.abs(d[p + 1] - 57) < 6 && " +
    "Math.abs(d[p + 2] - 53) < 6) red++; return c.width + 'x' + c.height + ' ' + red;"
  // the middle of the button that says `words`
  private def button(words: String): String = "var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT); " +
    "while (walk.nextNode()) if (walk.currentNode.textContent.trim() === '" + words + "') { " +
    "var b = walk.currentNode.parentElement.getBoundingClientRect(); " +
    "return (b.left + b.width / 2) + ' ' + (b.top + b.height / 2); } return '';"
  // every SVG the page draws from its own copy kept, to read what is written in it
  private val kept = "window.copies = []; var src = Object.getOwnPropertyDescriptor(HTMLImageElement.prototype, 'src'); " +
    "Object.defineProperty(HTMLImageElement.prototype, 'src', { get: src.get, set: function(v) { " +
    "if (String(v).indexOf('data:image/svg+xml') === 0) window.copies.push(decodeURIComponent(v)); src.set.call(this, v); } });"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString +
      "?demo=screenshot"
    val dir = Files.createTempDirectory("screenshot-check")
    val file = dir.resolve("photo.png")
    Files.write(file, java.util.Base64.getDecoder.decode(picture))
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[screenshot] ok " else "[screenshot] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      @volatile var choosers = Vector.empty[Json]
      b.listen((method, params) => if (method == "Page.fileChooserOpened") choosers :+= params)
      def said(words: String): List[String] = b.lines.toArray.map(_.toString).toList.filter(_.contains(words))
        .map(l => l.substring(l.indexOf(words) + words.length).trim)
      def logged(words: String): Task[Boolean] = DevTools.until(Task(said(words).nonEmpty), 30.0)(identity)
      def press(words: String): Task[Unit] = b.value(button(words)).flatMap { at =>
        val point = at.asString.split(' ').toList.flatMap(_.toDoubleOption)
        def mouse(kind: String): Task[Unit] = b.send("Input.dispatchMouseEvent", obj("type" -> str(kind),
          "x" -> num(point.headOption.getOrElse(0.0)), "y" -> num(point.lift(1).getOrElse(0.0)), "button" -> str("left"),
          "clickCount" -> num(1))).unit
        mouse("mousePressed").flatMap(_ => mouse("mouseReleased"))
      }
      def opened(count: Int): Task[Boolean] = DevTools.until(Task(choosers.size >= count), 30.0)(identity)
      for {
        _ <- b.addScript(kept)
        _ <- b.size(900, 1000)
        _ <- b.send("Page.setInterceptFileChooserDialog", obj("enabled" -> bool(true)))
        _ <- b.navigate(page)
        taken <- logged("screenshot: taken ")
        seen <- DevTools.until(b.value(shown).map(_.asString), 30.0)(_.nonEmpty)
        copies <- b.value("return window.copies.join(' ');").map(_.asString)
        // a pick left with no answer, then another, which answers it and is given the file
        _ <- press("Choose a picture")
        first <- opened(1)
        _ <- press("Choose a picture")
        second <- opened(2)
        dropped <- logged("screenshot: picked nothing")
        _ <- choosers.lastOption.flatMap(_.get("backendNodeId")).map(id => b.send("DOM.setFileInputFiles",
          obj("files" -> arr(str(file.toString)), "backendNodeId" -> id)).unit).getOrElse(Task.unit)
        picked <- logged("screenshot: picked image/png ")
      } yield {
        check("the page says it can take a picture (" + said("screenshot: supported ").mkString + ")",
          said("screenshot: supported ").exists(_.startsWith("true on Web")))
        check("a picture is taken, of the window's size (" + said("screenshot: taken ").mkString(", ") + ")",
          taken && said("screenshot: taken ").headOption.exists(_.startsWith("900x1000 ")))
        val red = seen.split(' ').lastOption.flatMap(_.toIntOption).getOrElse(0)
        // the bar is 480 by 24
        check("the page is in it, no blank: its red bar (" + seen + ")", seen.startsWith("900x1000 ") && red > 10000 && red < 13000)
        check("a password is in the page's copy only as dots", copies.contains("\u2022\u2022\u2022") &&
          !copies.contains("never in the picture"))
        check("a press opens the browser's picker, and the next pick answers one left with none", first && second && dropped)
        val size = Files.size(file).toString
        check("the file picked comes with its type and its bytes (" + said("screenshot: picked image/png ").mkString + ")",
          picked && said("screenshot: picked image/png ").contains(size + " bytes read " + size))
        ()
      }
    }.guarantee(Task {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
      ()
    }).map { _ =>
      println(if (failed.isEmpty) "[screenshot] all passed" else "[screenshot] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
