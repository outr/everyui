package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** What a call's pre-join step names its devices on the web, in a real (headless, muted) Chrome with its fake camera
  * and microphone (`--use-fake-device-for-media-stream`, no device of the machine's, no bus or sound server): the call
  * page (`sbt callPage/callBundle`, webcheck/call-page/out-web), its preview opened as it loads, naming the camera and
  * the microphone as Voidcraft's step does (the one chosen, else the first listed, else none). Let at the prompt (the
  * browser's fake prompt answering yes), the preview live names the fake devices; let before the page opened (the
  * permissions granted to the browser first), the same; refused at the prompt, the preview says refused (`Denied`) and
  * names none. Exits 1 where a check fails.
  *
  *   CallDevicesCheck <page dir> [--chrome <binary>]
  */
object CallDevicesCheck extends RapidApp {
  private val usage = "usage: CallDevicesCheck <page dir> [--chrome <binary>]"
  private val fake = List("--use-fake-device-for-media-stream")
  // nothing of the desktop's: no bus, no sound server
  private val quiet = Map("DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-call-check-bus",
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-call-check-pulse", "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-call-check-pipewire")

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[call devices] ok " else "[call devices] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    // the page opened in a browser of its own with `flags`, `before` done to it first, until both devices say `ends`:
    // every line it logged
    def opened(flags: List[String], ends: String, before: DevTools => Task[Unit] = _ => Task.unit): Task[List[String]] =
      DevTools.around(chrome, flags = fake ++ flags, env = quiet) { b =>
        def lines: List[String] = b.lines.toArray.map(_.toString).toList
        for {
          _ <- b.size(900, 520)
          _ <- before(b)
          _ <- b.navigate(page.toUri.toString)
          _ <- DevTools.until(Task(lines), 60.0)(l => l.exists(_.contains("preview camera " + ends)) &&
            l.exists(_.contains("preview mic " + ends)))
          // a moment for a list read as they went live to come back
          _ <- Task.sleep(1.second)
        } yield lines
      }
    def names(lines: List[String]): String =
      lines.filter(_.contains("call names ")).lastOption.map(l => l.substring(l.indexOf("call names ") + 11)).getOrElse("")
    def named(lines: List[String]): Boolean = {
      val n = names(lines)
      n.startsWith("camera=") && !n.contains("camera=none") && !n.contains("microphone=none")
    }
    for {
      let <- opened(List("--use-fake-ui-for-media-stream"), "Live")
      before <- opened(Nil, "Live", b => b.send("Browser.grantPermissions", obj("permissions" ->
        arr(str("audioCapture"), str("videoCapture")))).unit)
      refused <- opened(List("--use-fake-ui-for-media-stream=deny"), "Denied")
    } yield {
      check("let at the prompt: both live (" + let.filter(_.contains("preview ")).mkString(" / ") + ")",
        let.exists(_.contains("preview camera Live")) && let.exists(_.contains("preview mic Live")))
      check("let at the prompt: the fake devices named (" + names(let) + ")", named(let))
      check("let before the page opened: both live (" + before.filter(_.contains("preview ")).mkString(" / ") + ")",
        before.exists(_.contains("preview camera Live")) && before.exists(_.contains("preview mic Live")))
      check("let before the page opened: the fake devices named (" + names(before) + ")", named(before))
      check("refused at the prompt: both refused (" + refused.filter(_.contains("preview ")).mkString(" / ") + ")",
        refused.exists(_.contains("preview camera Denied(ByPerson)")) &&
          refused.exists(_.contains("preview mic Denied(ByPerson)")))
      check("refused at the prompt: none named (" + names(refused) + ")", names(refused) == "camera=none microphone=none")
      println(if (failed.isEmpty) "[call devices] all passed" else "[call devices] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
