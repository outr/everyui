package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** A right click on a link in a transcript, in a real (headless, muted) Chrome, with the protocol's own mouse: the call
  * page's `?case=links` (`sbt callPage/callBundle`). By default the link of an address keeps the browser's own menu:
  * the transcript is asked for none and the contextmenu event's default is left alone. With the app's menu asked for
  * over links (`&own=1`, `Link.appMenu`) the transcript's menu is asked for, handed the link (`ListPoint.link`), leads
  * with Copy link address, and the browser's is kept away; Shift with the right click still gives the browser's.
  * Exits 1 where a check fails.
  *
  *   LinkMenuCheck <page dir> [--chrome <binary>]
  */
object LinkMenuCheck extends RapidApp {
  private val usage = "usage: LinkMenuCheck <page dir> [--chrome <binary>]"
  private val href = "https://docs.example.com/guide"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[link menu] ok " else "[link menu] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def after(words: String, l: String): String = l.substring(l.indexOf(words) + words.length).trim
      def all(words: String): List[String] = lines.filter(_.contains(words)).map(l => after(words, l))
      // the right button pressed and let go at `x`, `y`, Shift held with `shift`, and a moment for what it does
      def rightClick(x: Double, y: Double, shift: Boolean): Task[Unit] = {
        def mouse(kind: String): Task[Unit] = b.send("Input.dispatchMouseEvent", obj("type" -> str(kind),
          "x" -> num(x), "y" -> num(y), "button" -> str(if (kind == "mouseMoved") "none" else "right"),
          "clickCount" -> num(1), "buttons" -> num(if (kind == "mousePressed") 2 else 0),
          "modifiers" -> num(if (shift) 8 else 0))).unit
        mouse("mouseMoved").flatMap(_ => mouse("mousePressed")).flatMap(_ => mouse("mouseReleased"))
          .flatMap(_ => Task.sleep(500.millis))
      }
      // whether the browser's own menu would show, told once the event has been everywhere it goes (heard first, at
      // the window, before anything can stop it on its way up)
      def watch: Task[Unit] = b.eval("window.addEventListener('contextmenu', function (e) { setTimeout(function () { " +
        "console.log('check-contextmenu prevented ' + e.defaultPrevented); }, 0); }, true); 1").unit
      def prevented: List[String] = all("check-contextmenu prevented ")
      // Escape pressed and let go: the menu put up closed
      def escape: Task[Unit] = {
        val fields = List("key" -> str("Escape"), "code" -> str("Escape"), "windowsVirtualKeyCode" -> num(27),
          "nativeVirtualKeyCode" -> num(27))
        b.send("Input.dispatchKeyEvent", obj((("type" -> str("rawKeyDown")) :: fields)*)).flatMap(_ =>
          b.send("Input.dispatchKeyEvent", obj((("type" -> str("keyUp")) :: fields)*))).unit
      }
      // the page opened as `query` asks, and the link's place on it
      def open(query: String): Task[Option[(Double, Double)]] = {
        val ready = all("links page ready").size
        for {
          _ <- b.navigate(page.toUri.toString + "?case=links" + query)
          _ <- DevTools.until(Task(all("links page ready").size > ready), 30.0)(identity)
          _ <- watch
        } yield all("links at ").lastOption.map(_.split(' ').toList.flatMap(_.toDoubleOption)).collect {
          case List(x, y) => (x, y)
        }
      }
      for {
        _ <- b.size(900, 600)
        browsers <- open("")
        _ <- browsers.fold(Task.unit)(at => rightClick(at._1, at._2, shift = false))
        browsersMenus = all("links menu ")
        browsersPrevented = prevented
        own <- open("&own=1")
        menusBefore = all("links menu ").size
        preventedBefore = prevented.size
        _ <- own.fold(Task.unit)(at => rightClick(at._1, at._2, shift = false))
        ownMenus = all("links menu ").drop(menusBefore)
        ownItems = all("links items ").lastOption
        ownPrevented = prevented.drop(preventedBefore)
        menusShift = all("links menu ").size
        preventedShift = prevented.size
        _ <- escape
        _ <- Task.sleep(300.millis)
        _ <- own.fold(Task.unit)(at => rightClick(at._1, at._2, shift = true))
      } yield {
        check("the link was found on the page, by default and with the app's menu", browsers.nonEmpty && own.nonEmpty)
        check("by default, no menu of the app's over the link (" + browsersMenus.mkString(" / ") + ")",
          browsersMenus.isEmpty)
        check("by default, the browser's own menu left to show (" + browsersPrevented.mkString(" / ") + ")",
          browsersPrevented.nonEmpty && browsersPrevented.forall(_ == "false"))
        check("with the app's menu, the transcript's asked for and handed the link (" + ownMenus.mkString(" / ") + ")",
          ownMenus == List(href))
        check("with the app's menu, Copy link address first (" + ownItems.getOrElse("") + ")",
          ownItems.exists(_.startsWith("Copy link address,")))
        check("with the app's menu, the browser's kept away (" + ownPrevented.mkString(" / ") + ")",
          ownPrevented.nonEmpty && ownPrevented.forall(_ == "true"))
        val shiftMenus = all("links menu ").drop(menusShift)
        val shiftPrevented = prevented.drop(preventedShift)
        check("Shift with the right click, no menu of the app's (" + shiftMenus.mkString(" / ") + ")", shiftMenus.isEmpty)
        check("Shift with the right click, the browser's own left to show (" + shiftPrevented.mkString(" / ") + ")",
          shiftPrevented.nonEmpty && shiftPrevented.forall(_ == "false"))
        println(if (failed.isEmpty) "[link menu] all passed" else "[link menu] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
