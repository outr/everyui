package everyui.checks

import scala.sys.process.*

/** What EveryUI's network client says it is on Android (UserAgentSpec's Android half; OkHttp's socket sends the headers
  * it is given from spice 1.10.22), on an emulator of the caller's (never a device: its serial must be an `emulator-`
  * one): the example's APK (`android/out-apk/everyui.apk`) launched with `demo=agent` (AgentDemo), which logs its
  * User-Agent and says it to a server of the check's own (AgentServer, on 127.0.0.1, reached through `adb reverse`):
  * a request and a socket's opening each carry it, `<App>/<version> EveryUI/<version> (Android <release>; <model>)`,
  * in place of OkHttp's own. Exits 1 where a check fails.
  *
  *   AgentAndroidCheck <emulator serial> [apk]
  */
object AgentAndroidCheck {
  private val activity = "com.outr.everyui/everyui.activity.MainActivity"

  def main(args: Array[String]): Unit = {
    val serial = args.headOption.getOrElse(sys.error("usage: AgentAndroidCheck <emulator serial> [apk]"))
    if (!serial.startsWith("emulator-")) sys.error("AgentAndroidCheck runs on an emulator alone, not " + serial)
    val apk = args.lift(1).getOrElse("android/out-apk/everyui.apk")
    def adb(words: String*): String = (Seq("adb", "-s", serial) ++ words).!!
    adb("install", "-r", apk)
    val server = new AgentServer
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[agent-android] ok " else "[agent-android] FAILED ") + what)
      if (!ok) failed :+= what
    }
    try {
      adb("reverse", "tcp:" + server.port, "tcp:" + server.port)
      adb("logcat", "-c")
      val at = "127.0.0.1:" + server.port
      adb("shell", "am", "start", "-S", "-W", "-n", activity, "--es", "demo", "agent", "--es", "http",
        "http://" + at + "/plain", "--es", "ws", "ws://" + at + "/socket")
      val plain = server.to("plain", 30.0)
      val socket = server.to("socket", 30.0)
      val lines = adb("logcat", "-d", "-s", "everyui:I", "AndroidRuntime:E").linesIterator.toList
      val agent = lines.collectFirst { case l if l.contains("[ui] agent ") && l.contains(" EveryUI/") =>
        l.substring(l.indexOf("[ui] agent ") + "[ui] agent ".length).trim
      }.getOrElse("")
      println("[agent-android] the app says: " + agent)
      println("[agent-android] the request came with: " + plain.flatMap(_.get("user-agent")).mkString(" | "))
      println("[agent-android] the socket opened with: " + socket.flatMap(_.get("user-agent")).mkString(" | "))
      check("the app names itself, EveryUI and Android", agent.contains(" EveryUI/") && agent.contains("(Android "))
      check("a request carries it", agent.nonEmpty && plain.flatMap(_.get("user-agent")) == List(agent))
      check("a socket opens with it, in place of OkHttp's own",
        agent.nonEmpty && socket.headOption.flatMap(_.get("user-agent")).contains(agent))
      check("no crash", !lines.exists(l => l.contains("FATAL") || l.contains("uncaught")))
    } finally {
      try adb("reverse", "--remove", "tcp:" + server.port) catch { case _: Throwable => () }
      try adb("shell", "am", "force-stop", "com.outr.everyui") catch { case _: Throwable => () }
      server.close()
    }
    println(if (failed.isEmpty) "[agent-android] all passed" else "[agent-android] failed: " + failed.size)
    if (failed.nonEmpty) sys.exit(1)
  }
}
