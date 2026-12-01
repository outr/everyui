package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** Boxes of lines in a page that scrolls, in a real Chrome, by the protocol's own wheel, touches and keys (Matt's
  * ruling of 2026-11-30, `TextArea.scrollChain`): the example's `demo=textscroll`. Each turn of the wheel over a note
  * whose words overflow scrolls its words while they can go, and only then the page, never both; over a box whose words
  * all show, the page at once; a read-only log the same; code's long lines sideways by a sideways turn. A finger's drag
  * the same way: the note's words first, the page by a drag once they are at their end. The page keys in the note
  * move its caret and its words (the page only as far as Chrome brings the note's top into view to show the caret), and
  * the page a page once they move nothing: the browser's own, as EveryUI scrolls the page itself on every other
  * backend. With `contain=1` (`ScrollChain.Contain`) neither the wheel nor a finger ever moves the page over the note.
  * Exits 1 where a check fails.
  *
  *   TextScrollCheck <page dir> [--chrome <binary>]
  */
object TextScrollCheck extends RapidApp {
  private val usage = "usage: TextScrollCheck <page dir> [--chrome <binary>]"

  // the box named `name` as `t` (by its label, as a screen reader hears it), and the page that scrolls it as `p`
  private def box(name: String): String = "var ts = document.querySelectorAll('textarea'), t = null; " +
    "for (var i = 0; i < ts.length; i++) if (ts[i].getAttribute('aria-label') === '" + name + "') t = ts[i]; " +
    "var p = t.parentElement; while (p && !(/(auto|scroll)/.test(getComputedStyle(p).overflowY) && " +
    "p.scrollHeight > p.clientHeight)) p = p.parentElement; "

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[textscroll] ok " else "[textscroll] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { browser =>
      def all(tasks: List[Task[Unit]]): Task[Unit] = tasks.foldLeft(Task.unit)((a, b) => a.flatMap(_ => b))
      // where the box's words and the page are scrolled to: (down, across, the page down), and the box's middle
      def state(name: String): Task[(Double, Double, Double)] = browser.value(box(name) +
        "return [t.scrollTop, t.scrollLeft, p.scrollTop]").map(_.asVector.map(_.asDouble)).map(v => (v(0), v(1), v(2)))
      def middle(name: String): Task[(Double, Double)] = browser.value(box(name) +
        "t.scrollIntoView({ block: 'center' }); var r = t.getBoundingClientRect(); " +
        "return [r.left + r.width / 2, r.top + r.height / 2]").map(_.asVector.map(_.asDouble)).map(v => (v(0), v(1)))
      // every box's words and the page back at their start, with the box shown where `middle` puts it
      def reset(name: String): Task[(Double, Double)] = for {
        _ <- browser.value(box(name) + "for (var i = 0; i < ts.length; i++) { ts[i].scrollTop = 0; ts[i].scrollLeft = 0; } " +
          "p.scrollTop = 0; return 0")
        at <- middle(name)
        _ <- browser.value(box(name) + "t.scrollTop = 0; t.scrollLeft = 0; return 0")
        _ <- Task.sleep(300.millis)
      } yield at
      def wheel(at: (Double, Double), dx: Double, dy: Double): Task[Unit] = for {
        _ <- browser.send("Input.dispatchMouseEvent", obj("type" -> str("mouseWheel"), "x" -> num(at._1),
          "y" -> num(at._2), "deltaX" -> num(dx), "deltaY" -> num(dy)))
        // past the browser's latching of a turn to what it began on
        _ <- Task.sleep(700.millis)
      } yield ()
      def touch(kind: String, points: List[(Double, Double)]): Task[Unit] =
        browser.send("Input.dispatchTouchEvent", obj("type" -> str(kind), "touchPoints" -> Arr(points.zipWithIndex
          .map { case ((x, y), i) => obj("x" -> num(x), "y" -> num(y), "id" -> num(i)) }.toVector))).unit
      // a finger put down at `at` and moved up `dy` (the words under it scrolled on), slowly, so it flings nothing
      def drag(at: (Double, Double), dy: Double): Task[Unit] = for {
        _ <- touch("touchStart", List(at))
        _ <- all((1 to 12).toList.map(i => touch("touchMove", List((at._1, at._2 - i * dy / 12.0)))
          .flatMap(_ => Task.sleep(30.millis))))
        _ <- Task.sleep(200.millis)
        _ <- touch("touchEnd", Nil)
        _ <- Task.sleep(600.millis)
      } yield ()
      // a step taken over the box named `name` until the page moves (at most `most`): what each moved, "words",
      // "page", "both" or "none"
      def steps(name: String, step: Task[Unit], most: Int): Task[List[String]] = {
        def go(moved: List[String]): Task[List[String]] =
          if (moved.lastOption.contains("page") || moved.size >= most) Task.pure(moved)
          else for {
            before <- state(name)
            _ <- step
            after <- state(name)
            w = after._1 != before._1
            p = after._3 != before._3
            next <- go(moved :+ (if (w && p) "both" else if (w) "words" else if (p) "page" else "none"))
          } yield next
        go(Nil)
      }
      // the note's words first, every step of them, and then the page
      def chained(how: String, moved: List[String]): Unit = {
        val words = moved.takeWhile(_ == "words")
        check(how + ": the note's words first, then the page, never both (" + moved.mkString(" ") + ")",
          words.size > 2 && moved.lastOption.contains("page") && !moved.contains("both") &&
            moved.drop(words.size).init.forall(_ == "none") && moved.size - words.size <= 2)
      }
      def key(name: String, code: Int): Task[Unit] = for {
        _ <- browser.send("Input.dispatchKeyEvent", obj("type" -> str("rawKeyDown"), "key" -> str(name),
          "code" -> str(name), "windowsVirtualKeyCode" -> num(code)))
        _ <- browser.send("Input.dispatchKeyEvent", obj("type" -> str("keyUp"), "key" -> str(name),
          "code" -> str(name), "windowsVirtualKeyCode" -> num(code)))
        _ <- Task.sleep(400.millis)
      } yield ()
      def open(query: String): Task[Unit] = for {
        _ <- browser.navigate(page + "?demo=textscroll" + query)
        _ <- DevTools.until(Task(browser.lines.toArray.exists(_.toString.contains("textscroll ok"))), 20.0)(identity)
        _ <- Task.sleep(300.millis)
      } yield ()
      for {
        _ <- browser.size(1000, 700)
        _ <- browser.call("Emulation.setTouchEmulationEnabled", obj("enabled" -> bool(true), "maxTouchPoints" -> num(5)))
        _ <- open("")
        // the wheel
        note <- reset("Note")
        moved <- steps("Note", wheel(note, 0.0, 100.0), 40)
        _ = chained("the wheel", moved)
        short <- reset("Short")
        page0 <- state("Short")
        _ <- wheel(short, 0.0, 100.0)
        s <- state("Short")
        _ = check("the wheel over a box whose words all show scrolls the page at once (" + s._3 + ")",
          s._3 > page0._3 && s._1 == 0.0)
        log <- reset("Log")
        logged <- steps("Log", wheel(log, 0.0, 100.0), 40)
        _ = check("read-only the same (" + logged.mkString(" ") + ")", logged.takeWhile(_ == "words").size > 2 &&
          logged.lastOption.contains("page") && !logged.contains("both"))
        code <- reset("Code")
        c0 <- state("Code")
        _ <- wheel(code, 100.0, 0.0)
        c <- state("Code")
        _ = check("a sideways turn over code scrolls its lines (" + c._2 + ") and not the page (" + (c._3 - c0._3) + ")",
          c._2 > 0.0 && c._3 == c0._3)
        // a finger
        note2 <- reset("Note")
        dragged <- steps("Note", drag(note2, 120.0), 40)
        _ = chained("a finger", dragged)
        short2 <- reset("Short")
        s1 <- state("Short")
        _ <- drag(short2, 120.0)
        s2 <- state("Short")
        _ = check("a finger over a box whose words all show scrolls the page at once (" + (s2._3 - s1._3) + ")",
          s2._3 - s1._3 > 60.0)
        // the page keys in the note
        note3 <- reset("Note")
        _ <- browser.send("Input.dispatchMouseEvent", obj("type" -> str("mousePressed"), "x" -> num(note3._1),
          "y" -> num(note3._2), "button" -> str("left"), "clickCount" -> num(1)))
        _ <- browser.send("Input.dispatchMouseEvent", obj("type" -> str("mouseReleased"), "x" -> num(note3._1),
          "y" -> num(note3._2), "button" -> str("left"), "clickCount" -> num(1)))
        _ <- Task.sleep(300.millis)
        _ <- browser.value(box("Note") + "t.setSelectionRange(0, 0); t.scrollTop = 0; p.scrollTop = 0; return 0")
        top <- browser.value(box("Note") + "return t.getBoundingClientRect().top - p.getBoundingClientRect().top")
          .map(_.asDouble)
        _ <- key("PageDown", 34)
        k1 <- state("Note")
        caret <- browser.value(box("Note") + "return t.selectionStart").map(_.asDouble)
        // (Chrome brings the box's top into view as it reveals the caret: the page goes no further than that)
        _ = check("PageDown in the note moves its caret (" + caret + ") and its words (" + k1._1 + "), and the page no " +
          "further than the note's top (" + k1._3 + " of " + top + ")", caret > 0.0 && k1._1 > 0.0 && k1._3 <= top + 1.0)
        _ <- browser.value(box("Note") + "t.setSelectionRange(t.value.length, t.value.length); " +
          "t.scrollTop = t.scrollHeight; return 0")
        _ <- Task.sleep(200.millis)
        k2a <- state("Note")
        _ <- key("PageDown", 34)
        k2 <- state("Note")
        _ = check("PageDown at the note's end scrolls the page a page (" + (k2._3 - k2a._3) + ")", k2._3 - k2a._3 > 300.0)
        // kept
        _ <- open("&contain=1")
        note4 <- reset("Note")
        kept <- steps("Note", wheel(note4, 0.0, 100.0), 30)
        _ = check("contained, the wheel never moves the page over the note (" + kept.mkString(" ") + ")",
          !kept.contains("page") && !kept.contains("both") && kept.contains("words"))
        note5 <- reset("Note")
        held <- steps("Note", drag(note5, 120.0), 20)
        _ = check("contained, nor does a finger (" + held.mkString(" ") + ")",
          !held.contains("page") && !held.contains("both") && held.contains("words"))
        errors = browser.lines.toArray.map(_.toString).filter(l => l.toLowerCase.contains("uncaught") || l.contains("ERROR"))
        _ = check("no error left uncaught" + errors.headOption.map(": " + _).getOrElse(""), errors.isEmpty)
      } yield ()
    }.map { _ =>
      println(if (failed.isEmpty) "[textscroll] all passed" else "[textscroll] failed: " + failed.mkString("; "))
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
