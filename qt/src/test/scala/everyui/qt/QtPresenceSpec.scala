package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** `Platform.onAway` means the window is not shown, on Qt as on every desktop backend, and a close is never away
  * (Voidcraft's desktop audit: `onAway` came only on a minimise, and an app flushing there lost what it wrote as the
  * window closed; closing is `Platform.onClose`). The example's `--demo=lifecycle` (LifecycleDemo, which logs each) as a
  * program on a display of the spec's own (QtOnDisplay), under both renderers: on an X server its window unmapped and
  * mapped again from outside, as a window manager does to a window on another workspace (xdotool, on that display
  * alone), is away and back; on a headless KWin its window minimised is away, KWin saying it is suspended (Qt 6.7 and
  * later), where Wayland tells a client nothing of its being minimised; and closing it either way is `closed`, with
  * nothing told away. */
class QtPresenceSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def logged(log: File, words: String, seconds: Double): Boolean = {
    def has: Boolean = log.isFile && new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(words)
    Progress.patiently(seconds)(has)
  }

  // xdotool on the spec's own display `display`, in an environment of its own (nothing of the desktop's); its output
  private def xdotool(display: String, args: String*): String = {
    val pb = new ProcessBuilder((Seq("timeout", "10", "xdotool") ++ args)*)
    val env = pb.environment()
    env.clear()
    env.put("PATH", "/usr/bin:/bin")
    env.put("DISPLAY", display)
    pb.redirectErrorStream(true)
    val p = pb.start()
    val out = scala.io.Source.fromInputStream(p.getInputStream, "UTF-8").mkString
    p.waitFor(20L, java.util.concurrent.TimeUnit.SECONDS)
    out.trim
  }

  private def lifecycle(ran: QtOnDisplay.Ran): List[String] =
    ran.lines.filter(_.contains("[ui] lifecycle: ")).map(_.split("\\[ui\\] lifecycle: ", 2).last)

  for (renderer <- QtOnDisplay.renderers) {
    s"A window drawn by $renderer on an X server" should {
      lazy val ran = {
        val dir = SpecTarget("everyui-qt-presence-spec/x11-" + renderer).getAbsoluteFile
        val unmapped = new File(dir, "unmapped")
        val mapped = new File(dir, "mapped")
        List(unmapped, mapped).foreach(_.delete())
        var display = ""
        val walk = List("wait:3", "log:unmap", "await:" + unmapped.getPath + ":60",
          "log:map", "await:" + mapped.getPath + ":60", "wait:0.5", "log:close", "close", "wait:3", "quit").mkString(";")
        QtOnDisplay.run(SpecApps.example, Seq("--demo=lifecycle", "--size=480x320", "--assets=" + QtOnDisplay.assets),
          walk, "1", dir, renderer = renderer, env = d => { display = d; Map.empty }, alongside = log => {
            if (logged(log, "[walk] log:unmap", 60)) {
              val window = xdotool(display, "search", "--onlyvisible", "--name", "EveryUI").linesIterator.toList.lastOption
                .getOrElse("")
              xdotool(display, "windowunmap", window)
              logged(log, "lifecycle: away", 10)
              unmapped.createNewFile()
              if (logged(log, "[walk] log:map", 30)) {
                xdotool(display, "windowmap", window)
                logged(log, "lifecycle: resumed", 10)
              }
              mapped.createNewFile()
            }
          })
      }
      def clue: String = ran.lines.takeRight(40).mkString("\n")

      "be away while it is unmapped, as on another workspace, and back as it is mapped again" in withClue(clue) {
        ran.code shouldBe 0
        ran.after("[walk] log:unmap").takeWhile(!_.contains("[walk] log:map")).exists(_.contains("lifecycle: away 1")) shouldBe true
        ran.after("[walk] log:map").takeWhile(!_.contains("[walk] log:close")).exists(_.contains("lifecycle: resumed 1")) shouldBe true
      }
      "never be away at launch, nor as it closes, which is onClose" in withClue(clue) {
        lifecycle(ran) shouldBe List("started", "away 1", "resumed 1", "closed")
      }
    }
  }

  "A window on a Wayland compositor" should {
    lazy val ran = {
      val dir = SpecTarget("everyui-qt-presence-spec/wayland").getAbsoluteFile
      val walk = List("wait:3", "handle", "log:minimise", "minimise", "until:lifecycle: away:10",
        "wait:0.5", "log:close", "close", "wait:3", "quit").mkString(";")
      QtOnDisplay.run(SpecApps.example, Seq("--demo=lifecycle", "--size=480x320", "--assets=" + QtOnDisplay.assets),
        walk, "1", dir, wayland = true)
    }
    def clue: String = ran.lines.takeRight(40).mkString("\n")

    "be named to the portal by the handle the compositor gives for it" in withClue(clue) {
      ran.lines.exists(_.matches(".*\\[walk\\] handle wayland:.+")) shouldBe true
    }
    "be away once it is minimised, the compositor showing it nowhere, and closing it is not away" in withClue(clue) {
      ran.code shouldBe 0
      ran.after("[walk] log:minimise").takeWhile(!_.contains("[walk] log:close")).exists(_.contains("lifecycle: away 1")) shouldBe true
      lifecycle(ran) shouldBe List("started", "away 1", "closed")
    }
  }
}
