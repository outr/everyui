package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths

/** ScaleControl's − and + in a real (headless, muted) Chrome, clicked with the protocol's own mouse as Chrome hands a
  * mouse's: the call page's `?case=scale` (`sbt callPage/callBundle`). Each click on − or + is a step, though the step
  * changes the size the click is read over as it climbs; a click on the percentage, and Enter with the focus on the
  * control, go back to 100%, and nothing else does (on Qt the control's own click, Enter's, took the click − or +
  * had consumed and went back to 100%). Exits 1 where a check fails.
  *
  *   ScaleClickCheck <page dir> [--chrome <binary>]
  */
object ScaleClickCheck extends RapidApp {
  private val usage = "usage: ScaleClickCheck <page dir> [--chrome <binary>]"
  // where ScalePage puts the control, and its parts' places along it (ScaleControl: −, the percentage, +)
  private val left = 40.0
  private val top = 40.0
  private val tall = 36.0
  private val middle = 64.0

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[scale clicks] ok " else "[scale clicks] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def logged(words: String): Task[Boolean] = DevTools.until(Task(lines.exists(_.contains(words))), 30.0)(identity)
      // the size chosen, as the page last said it (`scale <factor>`), 1 before it said one
      def chosen: Double = lines.flatMap { l =>
        val at = l.indexOf("scale ")
        if (at < 0) None else l.substring(at + 6).trim.toDoubleOption
      }.lastOption.getOrElse(1.0)
      def mouse(kind: String, x: Double, y: Double): Task[Unit] =
        b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
          "button" -> str(if (kind == "mouseMoved") "none" else "left"), "clickCount" -> num(1),
          "buttons" -> num(if (kind == "mousePressed") 1 else 0))).unit
      // a click at the control's point `x` along it, its middle down, in the page's pixels at the size now, and a
      // moment for what it does
      def click(x: Double): Task[Unit] = {
        val s = chosen
        val (px, py) = ((left + x) * s, (top + tall / 2.0) * s)
        mouse("mouseMoved", px, py).flatMap(_ => mouse("mousePressed", px, py))
          .flatMap(_ => mouse("mouseReleased", px, py)).flatMap(_ => Task.sleep(scala.concurrent.duration.FiniteDuration(400, "ms")))
      }
      val minus = tall / 2.0
      val percentage = tall + middle / 2.0
      val plus = tall + middle + tall / 2.0
      def enter: Task[Unit] = {
        val fields = List("key" -> str("Enter"), "code" -> str("Enter"), "windowsVirtualKeyCode" -> num(13),
          "nativeVirtualKeyCode" -> num(13))
        b.send("Input.dispatchKeyEvent", obj((("type" -> str("rawKeyDown")) :: fields)*)).flatMap(_ =>
          b.send("Input.dispatchKeyEvent", obj((("type" -> str("keyUp")) :: fields)*))).flatMap(_ =>
          Task.sleep(scala.concurrent.duration.FiniteDuration(400, "ms")))
      }
      var seen = List.empty[(String, Double)]
      def after(what: String, step: Task[Unit]): Task[Unit] = step.map(_ => seen :+= (what, chosen))
      for {
        _ <- b.size(600, 300)
        _ <- b.navigate(page.toUri.toString + "?case=scale")
        ready <- logged("scale page ready")
        drawn = lines.exists(l => l.contains("scale drawn ") &&
          l.substring(l.indexOf("scale drawn ") + 12).trim.toDoubleOption.contains(1.0))
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(500, "ms"))
        _ <- after("+", click(plus))
        _ <- after("+", click(plus))
        _ <- after("−", click(minus))
        _ <- after("−", click(minus))
        _ <- after("−", click(minus))
        _ <- after("the percentage", click(percentage))
        _ <- after("−", click(minus))
        _ <- after("Enter", enter)
        _ <- after("+", click(plus))
      } yield {
        check("the page was up, drawn at 1", ready && drawn)
        val wanted = List(1.1, 1.2, 1.1, 1.0, 0.9, 1.0, 0.9, 1.0, 1.1)
        seen.zip(wanted).zipWithIndex.foreach { case (((what, got), want), i) =>
          check("click " + (i + 1) + ", " + what + ": " + got + " (" + want + " wanted)", math.abs(got - want) < 1e-6)
        }
        println(if (failed.isEmpty) "[scale clicks] all passed" else "[scale clicks] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
