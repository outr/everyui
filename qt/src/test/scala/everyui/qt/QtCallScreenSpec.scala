package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A screen shared from a call on Qt as on a Wayland desktop, through the desktop portal's ScreenCast and PipeWire, all
  * of them the spec's own (`ScreenCastStage`: a bus that starts nothing, a PipeWire with a test pattern for its screen,
  * a fake portal handing it out) and its LiveKit on the loopback (`LocalLiveKit`), never the person's: the example's
  * `--demo=call`, under each renderer, Ada sharing the first source offered (`--share=1`, `CallPrompts.screen`) and Ben
  * receiving it in his view of her screen (the `ScreenShareView` under the tiles). The portal is asked as a portal is
  * (CreateSession, SelectSources, Start, OpenPipeWireRemote), and Ben's view shows the pattern, not the X display. */
class QtCallScreenSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  // a point of Ben's view of Ada's screen (the ScreenShareView under her tile, the screen whole inside it) where the
  // test pattern shows its colour
  private val (x, y, colour) = (275, 350, "ff00ff")

  for (renderer <- QtOnDisplay.renderers) {
    s"A screen shared on Wayland under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(new File("target/everyui-qt-call-screen-spec/" + renderer).getAbsoluteFile)
      lazy val stage = new ScreenCastStage(new File(dir, "desktop"))
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        // (the server stopped too where the stage cannot be had)
        try {
          assume(stage.available, "no PipeWire, dbus-daemon, cc or libsystemd for the fake portal: " +
            new File(dir, "desktop").getAbsolutePath)
          QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
            "--token=" + server.token("ada", "Ada"), "--token2=" + server.token("ben", "Ben"), "--allow=1", "--share=1"),
            List("until:ben state Connected:60", "key:j", "until:call state Connected:60", "wait:2", "key:s",
              "until:ben people ben:mic:cam:- ada:mic:cam:screen:60",
              s"shows:$x:$y:$colour:48:60",
              "screen:" + new File(dir, "shared.png"), "quit").mkString(";"), "1", dir, seconds = 240,
            renderer = renderer, env = _ => CallSpecs.env(dir) ++ stage.env, scratch = true)
        } finally {
          stage.stop()
          server.stop()
        }
      }
      def said: List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def clue = ran.lines.takeRight(60).mkString("\n") + "\nportal:\n" + stage.said

      "share it through the desktop portal's ScreenCast" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("until ran out")) shouldBe false
          said.exists(_.contains("call send Screen true None")) shouldBe true
          List("CreateSession", "SelectSources", "Start", "OpenPipeWireRemote")
            .foreach(m => stage.said should include("portal " + m))
        }
      }
      "send what PipeWire gives, which Ben receives and draws" in {
        withClue(clue) {
          said.exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:screen")) shouldBe true
          ran.lines.exists(_.contains("shows ran out")) shouldBe false
        }
      }
    }
  }
}
