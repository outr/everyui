package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** A mouse's drag begun on a picture in a real (headless, muted) Chrome, by the protocol's own mouse: the call page's
  * `?case=picture` (`sbt callPage/callBundle`). The app hears every move and the release (Chrome took the drag of an
  * `<img>` for its own: one move, then nothing), and the picture is still what a right click there finds, for the
  * browser's own "Save image as…". Exits 1 where a check fails.
  *
  *   PictureDragCheck <page dir> [--chrome <binary>]
  */
object PictureDragCheck extends RapidApp {
  private val usage = "usage: PictureDragCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[picture drag] ok " else "[picture drag] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def logged(words: String, seconds: Double): Task[Boolean] =
        DevTools.until(Task(lines.exists(_.contains(words))), seconds)(identity)
      def mouse(kind: String, x: Double, down: Boolean): Task[Unit] =
        b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(140.0),
          "button" -> str("left"), "clickCount" -> num(1), "buttons" -> num(if (down) 1 else 0))).unit
      val places = (1 to 12).map(i => 100.0 + i * 10).toList
      for {
        _ <- b.size(600, 300)
        _ <- b.navigate(page.toUri.toString + "?case=picture")
        ready <- logged("picture page ready", 30.0)
        _ <- Task.sleep(300.millis)
        _ <- mouse("mousePressed", 100.0, down = true)
        _ <- places.foldLeft(Task.unit)((t, x) => t.flatMap(_ => mouse("mouseMoved", x, down = true)).flatMap(_ => Task.sleep(30.millis)))
        _ <- mouse("mouseReleased", 220.0, down = false)
        ended <- logged("picture let go", 10.0)
        under <- b.value("return document.elementFromPoint(150, 140).tagName;")
      } yield {
        check("the picture was up", ready)
        check("the last move was heard, at 220", lines.exists(_.contains("picture at 220")))
        check("the release was heard", ended)
        check("a press there finds the picture itself: " + under, under.toString.contains("IMG"))
        println(if (failed.isEmpty) "[picture drag] all passed" else "[picture drag] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
