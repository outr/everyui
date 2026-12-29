package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths

/** Which WebView's page has the keyboard (`WebView.focusedPage`), in a real (headless, muted) Chrome, with the protocol's
  * own mouse and keys: the call page's `?case=frames` (`sbt callPage/callBundle`), two sandboxed pages beside a field. A
  * press in a page says it, one in the field none; from one page straight to the other the browser tells the app
  * nothing, and it is said as the pointer comes back over the app's page; the tab left for another is none, and the page
  * again as it is back; and a view hidden, or taken apart, while its page has the keyboard is none.
  * And the page given the keyboard by the app (`WebView.focusPage`), never pressed itself: from a press on a box of the
  * app's, and from the field as it is typed in, the keys typed after it the page's. Exits 1 where a check fails.
  *
  *   FrameFocusCheck <page dir> [--chrome <binary>]
  */
object FrameFocusCheck extends RapidApp {
  private val usage = "usage: FrameFocusCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[frame focus] ok " else "[frame focus] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def logged(words: String): Task[Boolean] = DevTools.until(Task(lines.exists(_.contains(words))), 30.0)(identity)
      // the page said last to have the keyboard, waited for until it is `who`
      def said: String = lines.filter(_.contains("frames focused ")).lastOption
        .map(_.split("frames focused ", 2).last.trim).getOrElse("nothing said")
      def now(what: String, who: String): Task[Unit] =
        DevTools.until(Task(said), 30.0)(_ == who).map(last => check(what + " (" + last + ")", last == who))
      def mouse(kind: String, x: Double, y: Double): Task[Unit] =
        b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
          "button" -> str(if (kind == "mouseMoved") "none" else "left"), "clickCount" -> num(1),
          "buttons" -> num(if (kind == "mousePressed") 1 else 0))).unit
      def click(at: (Double, Double)): Task[Unit] = mouse("mouseMoved", at._1, at._2)
        .flatMap(_ => mouse("mousePressed", at._1, at._2)).flatMap(_ => mouse("mouseReleased", at._1, at._2))
      def key(letter: String): Task[Unit] = {
        val code = letter.toUpperCase.head.toInt
        val fields = List("key" -> str(letter), "code" -> str("Key" + letter.toUpperCase),
          "windowsVirtualKeyCode" -> num(code), "nativeVirtualKeyCode" -> num(code))
        b.send("Input.dispatchKeyEvent", obj((("type" -> str("rawKeyDown")) :: fields)*)).flatMap(_ =>
          b.send("Input.dispatchKeyEvent", obj((("type" -> str("keyUp")) :: fields)*))).unit
      }
      // the middle of the page's `n`th element `tag`
      def middle(tag: String, n: Int): Task[(Double, Double)] = b.value("var r = document.querySelectorAll('" + tag +
        "')[" + n + "].getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2];")
        .map(v => (v.asVector(0).asDouble, v.asVector(1).asDouble))
      for {
        _ <- b.size(900, 520)
        _ <- b.navigate(page.toUri.toString + "?case=frames")
        ready <- logged("frames page ready")
        _ = check("both pages were shown", ready)
        field <- middle("input", 0)
        // (the box right of the field, before either page has been pressed)
        _ <- click((490.0, 40.0))
        _ <- now("given by a press on the app's own, the page says it", "a")
        given1 <- DevTools.until(key("m").map(_ => lines.exists(_.contains("frames a key m"))), 30.0)(identity)
        _ = check("and the keys typed then are its", given1)
        _ <- click(field)
        _ <- now("the field pressed, none", "none")
        _ <- b.send("Input.insertText", obj("text" -> str("g")))
        _ <- now("given from the field typed in, the page again", "a")
        given2 <- DevTools.until(key("n").map(_ => lines.exists(_.contains("frames a key n"))), 30.0)(identity)
        _ = check("and the keys typed then are its, not the field's", given2)
        words <- b.value("return document.querySelector('input').value;")
        _ = check("the field has only what was typed in it (" + words.asString + ")", words.asString == "g")
        _ <- click(field)
        _ <- now("the field pressed again, none", "none")
        first <- middle("iframe", 0)
        second <- middle("iframe", 1)
        _ <- click(first)
        _ <- now("a press in a page says it", "a")
        _ <- click(field)
        _ <- now("a press in a field of the app's, none", "none")
        _ <- click(first)
        _ <- now("a press in the page again says it", "a")
        _ <- click(second)
        _ <- mouse("mouseMoved", field._1, field._2)
        _ <- now("straight to the other page, said as the pointer is back over the app's", "b")
        // (as a person's press opens one: a page may open none by itself)
        _ <- b.send("Runtime.evaluate", obj("expression" -> str("window.open('about:blank'); 1"), "userGesture" -> bool(true)))
        _ <- now("the tab left for another, none", "none")
        _ <- b.send("Page.bringToFront")
        _ <- now("the tab back, the page again", "b")
        _ <- key("x")
        heard <- logged("frames b key x")
        _ = check("a key typed then is the page's", heard)
        _ <- now("its view taken apart, none", "none")
        _ <- click(first)
        _ <- now("a press in the page left says it", "a")
        // (the browser says the frame is focused before it sends the keys there: typed until one is heard, so that none
        // is lost on the way)
        typed <- DevTools.until(key("k").map(_ => lines.exists(_.contains("frames a key k"))), 30.0)(identity)
        _ = check("and the keys are its", typed)
        _ <- key("h")
        hid <- logged("frames a key h")
        _ = check("the key that hides it heard", hid)
        _ <- now("its view hidden, none", "none")
      } yield {
        println(if (failed.isEmpty) "[frame focus] all passed" else "[frame focus] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
