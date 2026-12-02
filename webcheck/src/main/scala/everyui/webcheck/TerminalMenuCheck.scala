package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** A terminal's context menu on the web, in a real (headless, muted) Chrome: the terminal demo's page (`sbt
  * terminalDemo/demoBundle`, terminal/demo/out-web), its xterm.js in the app's own page, right-clicked by the protocol's
  * own mouse over the terminal. The click is heard where it was, in the terminal's own coordinates, with nothing
  * selected (`terminal secondary`); EveryUI's own Menu is open over it with Copy (out of use), Paste, Select all and
  * Clear (`terminal menu open ...`), and the browser's own menu was kept away (the contextmenu event's default
  * prevented). Exits 1 where a check fails.
  *
  *   TerminalMenuCheck <page dir> [--chrome <binary>]
  */
object TerminalMenuCheck extends RapidApp {
  private val usage = "usage: TerminalMenuCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[terminal] ok " else "[terminal] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def said(words: String): Option[String] =
        b.lines.toArray.map(_.toString).find(_.contains(words)).map(l => l.substring(l.indexOf(words) + words.length).trim)
      def logged(words: String): Task[Boolean] = DevTools.until(Task(said(words).nonEmpty), 30.0)(identity)
      def mouse(kind: String, x: Double, y: Double): Task[Unit] =
        b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
          "button" -> str(if (kind == "mouseMoved") "none" else "right"), "clickCount" -> num(1),
          "buttons" -> num(if (kind == "mousePressed") 2 else 0))).unit
      for {
        _ <- b.size(1280, 800)
        _ <- b.navigate(page.toUri.toString)
        ready <- logged("terminal at ")
        // whether the browser's own menu would show: the event's default, as it ends its way up at the window
        _ <- b.eval("window.addEventListener('contextmenu', function (e) { " +
          "console.log('check-contextmenu prevented ' + e.defaultPrevented); }, false); 1")
        _ <- Task.sleep(1.second)
        _ <- mouse("mouseMoved", 300.0, 320.0)
        _ <- mouse("mousePressed", 300.0, 320.0)
        _ <- mouse("mouseReleased", 300.0, 320.0)
        heard <- logged("terminal menu ")
        _ <- Task.sleep(300.millis)
      } yield {
        check("the terminal was made", ready)
        val at = said("terminal at ").getOrElse("").split(' ').toList.flatMap(_.toIntOption)
        val click = said("terminal secondary ").getOrElse("").split(' ').toList
        check("the click heard where it was, in the terminal's coordinates, nothing selected (" + click.mkString(" ") + ")",
          at.size == 2 && click.size == 4 && click.take(2).flatMap(_.toIntOption).size == 2 &&
            math.abs(click.head.toInt - (300 - at.head)) <= 1 && math.abs(click(1).toInt - (320 - at(1))) <= 1 &&
            click.drop(2) == List("false", "0"))
        check("EveryUI's menu open with its four entries (" + said("terminal menu ").getOrElse("") + ")",
          heard && said("terminal menu ").contains("open Copy(off),Paste,Select all,Clear"))
        check("the browser's own menu kept away (" + b.lines.toArray.map(_.toString).filter(_.contains("check-contextmenu")).mkString(" / ") + ")",
          said("check-contextmenu prevented ").contains("true"))
        ()
      }
    }.map { _ =>
      println(if (failed.isEmpty) "[terminal] all passed" else "[terminal] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
