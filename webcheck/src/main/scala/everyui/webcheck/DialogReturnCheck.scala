package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths

/** Return and Escape in EveryUI's dialogs on the web, in a real (headless, muted) Chrome: the call page's `?case=dialog`
  * (`sbt callPage/callBundle`), EveryUI's ask for the camera and microphone as Qt puts it up (Don't allow its cancel,
  * Allow its default). Return as it opens presses Allow (Voidcraft's Return only closed it: it opened on Don't allow);
  * Escape presses Don't allow; a click on its words (which lets the focus go, as a page does) and then Return presses
  * Allow; and a `Dialogs.confirm` answers true to Return. The keys are the protocol's own, as Chrome hands a keyboard's.
  * Each is told to a
  * screen reader as a dialog over all else, by its title (`role`, `aria-label`, `aria-modal`). Exits 1 where a check fails.
  *
  *   DialogReturnCheck <page dir> [--chrome <binary>]
  */
object DialogReturnCheck extends RapidApp {
  private val usage = "usage: DialogReturnCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[dialog keys] ok " else "[dialog keys] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def logged(words: String): Task[Boolean] = DevTools.until(Task(lines.exists(_.contains(words))), 30.0)(identity)
      def key(name: String, code: Int): Task[Unit] = {
        val fields = List("key" -> str(name), "code" -> str(name), "windowsVirtualKeyCode" -> num(code),
          "nativeVirtualKeyCode" -> num(code))
        b.send("Input.dispatchKeyEvent", obj((("type" -> str("rawKeyDown")) :: fields)*)).flatMap(_ =>
          b.send("Input.dispatchKeyEvent", obj((("type" -> str("keyUp")) :: fields)*))).unit
      }
      def mouse(kind: String, x: Double, y: Double): Task[Unit] =
        b.send("Input.dispatchMouseEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
          "button" -> str(if (kind == "mouseMoved") "none" else "left"), "clickCount" -> num(1),
          "buttons" -> num(if (kind == "mousePressed") 1 else 0))).unit
      // the middle of the dialog's words, where a click lands on nothing that takes the focus
      def words: Task[(Double, Double)] = b.value("var w = Array.from(document.querySelectorAll('*')).find(function (e) " +
        "{ return e.children.length === 0 && e.textContent === 'A call wants them.'; }); var r = w.getBoundingClientRect(); " +
        "return [r.left + r.width / 2, r.top + r.height / 2];").map(v => (v.asVector(0).asDouble, v.asVector(1).asDouble))
      // each dialog up as a reader has it: its role, whether it is modal, its name and its description
      def told: Task[String] = b.value("return Array.from(document.querySelectorAll('[role=dialog],[role=alertdialog]')).map(" +
        "function (e) { return ['role', 'aria-modal', 'aria-label', 'aria-description'].map(function (a) { " +
        "return e.getAttribute(a) || ''; }).join('|'); }).join(' + ');").map(_.asString)
      for {
        _ <- b.size(900, 520)
        _ <- b.navigate(page.toUri.toString + "?case=dialog")
        up1 <- logged("dialog up 1")
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(500, "ms"))
        askTold <- told
        _ <- key("Enter", 13)
        first <- logged("dialog answered 1 ")
        up2 <- logged("dialog up 2")
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(500, "ms"))
        _ <- key("Escape", 27)
        second <- logged("dialog answered 2 ")
        up3 <- logged("dialog up 3")
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(500, "ms"))
        at <- words
        _ <- mouse("mouseMoved", at._1, at._2)
        _ <- mouse("mousePressed", at._1, at._2)
        _ <- mouse("mouseReleased", at._1, at._2)
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(300, "ms"))
        _ <- key("Enter", 13)
        third <- logged("dialog answered 3 ")
        confirmUp <- logged("confirm up")
        _ <- Task.sleep(scala.concurrent.duration.FiniteDuration(500, "ms"))
        confirmTold <- told
        _ <- key("Enter", 13)
        confirmed <- logged("confirm answered ")
      } yield {
        def said(words: String): String = lines.find(_.contains(words)).map(l => l.substring(l.indexOf(words))).getOrElse("")
        check("the ask was put up", up1 && up2 && up3)
        check("Return as it opens presses Allow (" + said("dialog answered 1 ") + ")",
          first && said("dialog answered 1 ") == "dialog answered 1 Allow")
        check("Escape presses Don't allow (" + said("dialog answered 2 ") + ")",
          second && said("dialog answered 2 ") == "dialog answered 2 Don't allow")
        check("a click on its words, then Return, presses Allow (" + said("dialog answered 3 ") + ")",
          third && said("dialog answered 3 ") == "dialog answered 3 Allow")
        check("a confirmation answers true to Return (" + said("confirm answered ") + ")",
          confirmUp && confirmed && said("confirm answered ") == "confirm answered true")
        check("the ask is a dialog by its title (" + askTold + ")",
          askTold == "dialog|true|Use your camera and microphone?|")
        check("a confirmation is one too, with what it asks (" + confirmTold + ")",
          confirmTold == "dialog|true|Publish?|Everyone sees it.")
        println(if (failed.isEmpty) "[dialog keys] all passed" else "[dialog keys] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
