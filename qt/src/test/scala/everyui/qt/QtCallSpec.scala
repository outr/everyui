package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Calls on Qt (everyui.render.QtCalls: LiveKit's client in a page of Qt WebEngine's) against a LiveKit server of the
  * spec's own on the loopback (`LocalLiveKit`), the example's `--demo=call` on an X display of the spec's own
  * (QtOnDisplay), under each renderer, in an environment built from nothing: Chromium's fake camera and microphone, its
  * sound muted, no sound server, no bus of the desktop's. Ada previews her devices and joins from the preview, Ben joins
  * from the same app; Ada's fake camera and microphone are published and Ben's received, his picture drawn in his tile
  * and hers in hers; her microphone muted and unmuted as Ben sees it; a screen shared (the first, by `CallPrompts`);
  * she leaves. A second run refuses the devices at EveryUI's own dialog, and cancels its screen picker. */
class QtCallSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  // the fake camera's ground, a green, under the tiles' lower left (it is drawn filling them)
  private val green = "008a00"

  for (renderer <- QtOnDisplay.renderers) {
    s"A call under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(new File("target/everyui-qt-call-spec/" + renderer).getAbsoluteFile)
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + server.token("ada", "Ada"), "--token2=" + server.token("ben", "Ben"), "--allow=1", "--share=1"),
          List("until:preview camera Live:60", "until:preview level heard:30", "until:ben state Connected:60",
            "key:j", "until:call state Connected:60",
            "until:call people ada:mic:cam:- ben:mic:cam:-:60", "until:ben people ben:mic:cam:- ada:mic:cam:-:60",
            // Ben's picture in his tile, Ada's in hers
            s"shows:560:220:$green:48:60", s"shows:120:220:$green:48:60", "screen:" + new File(dir, "call.png"),
            "until:call speaking :60",
            "key:m", "until:ben people ben:mic:cam:- ada:-:cam:-:30", "key:m", "until:call send Microphone true None:30",
            "wait:3", "key:s", "until:ben people ben:mic:cam:- ada:mic:cam:screen:60",
            "key:l", "until:call state Ended(Left):30", "wait:3", "quit").mkString(";"), "1", dir, seconds = 300,
          renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
        finally server.stop()
      }
      // what the app said (the walk's own lines say what it waited for, and are not)
      def lines: List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def clue = (ran.lines.filter(l => l.contains("ran out") || l.contains("preview ")) ++ lines.takeRight(50)).mkString("\n")
      def after(mark: String): List[String] = lines.dropWhile(!_.contains(mark))

      "have a call engine, with the web guests' module" in {
        withClue(clue) {
          lines.exists(_.contains("call supported true")) shouldBe true
          ran.code shouldBe 0
          ran.lines.exists(_.contains("until ran out")) shouldBe false
          ran.lines.exists(_.contains("shows ran out")) shouldBe false
        }
      }
      "preview the fake camera and microphone, then join the room from the preview" in {
        withClue(clue) {
          lines.exists(_.contains("preview camera Live")) shouldBe true
          lines.exists(_.contains("preview level heard")) shouldBe true
          lines.exists(_.contains("call state Connected")) shouldBe true
        }
      }
      "publish Ada's camera and microphone, and receive Ben's" in {
        withClue(clue) {
          lines.exists(_.contains("call people ada:mic:cam:- ben:mic:cam:-")) shouldBe true
          lines.exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:-")) shouldBe true
          ran.lines.exists(_.contains("[walk] shows:560:220")) shouldBe true
          ran.lines.exists(_.contains("[walk] shows:120:220")) shouldBe true
          lines.exists(_.contains("call speaking ")) shouldBe true
        }
      }
      "mute and unmute Ada's microphone, as Ben hears it" in {
        withClue(clue) {
          val muted = after("call send Microphone false None")
          muted.exists(_.contains("ben people ben:mic:cam:- ada:-:cam:-")) shouldBe true
          after("call send Microphone true None").exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:")) shouldBe true
        }
      }
      "share a screen, chosen by the app" in {
        withClue(clue) {
          lines.exists(_.contains("call send Screen true None")) shouldBe true
          lines.exists(_.contains("ben people ben:mic:cam:- ada:mic:cam:screen")) shouldBe true
        }
      }
      "leave, Ben seeing Ada go" in {
        withClue(clue) {
          val left = after("call state Ended(Left)")
          left.nonEmpty shouldBe true
          left.exists(_.matches(".*ben people ben:mic:cam:-\\s*$")) shouldBe true
        }
      }
    }

    s"A call whose devices are refused under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(new File("target/everyui-qt-call-spec/" + renderer + "-refused").getAbsoluteFile)
      lazy val server = new LocalLiveKit(new File(dir, "server"))
      lazy val ran = {
        assume(server.available, "no LiveKit server to run (EVERYUI_LIVEKIT_SERVER, or its image in podman)")
        // EveryUI's own dialogs: Escape presses "Don't allow" (Return would press Allow, its default), and Return the
        // picker's Cancel, which has the focus
        try QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520", "--url=" + server.url,
          "--token=" + server.token("ada", "Ada")),
          List("until:[call] asking for the microphone and the camera:60", "wait:1", "key:Escape",
            "until:preview camera Denied:30", "key:j", "until:call state Connected:60", "key:m",
            "until:call send Microphone true:30", "key:s", "until:[call] asking which screen to share:30", "wait:1",
            "key:Enter", "until:call send Screen true:30", "quit").mkString(";"), "1", dir, seconds = 240,
          renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
        finally server.stop()
      }
      def clue = ran.lines.takeRight(60).mkString("\n")
      def said: List[String] = ran.lines.filterNot(_.contains("[walk]"))

      "refuse the camera and the microphone, as the person said at EveryUI's dialog" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("until ran out")) shouldBe false
          said.exists(_.contains("preview camera Denied(ByPerson)")) shouldBe true
          said.exists(_.contains("call access microphone MediaPermission(Refused,Some(ByPerson))")) shouldBe true
        }
      }
      "join all the same, and answer the microphone turned on with the refusal, not asking again" in {
        withClue(clue) {
          said.exists(_.contains("call state Connected")) shouldBe true
          said.exists(_.contains("call send Microphone true Some(ByPerson)")) shouldBe true
          said.count(_.contains("[call] asking for")) shouldBe 1
        }
      }
      "refuse a screen whose picker was cancelled" in {
        withClue(clue) {
          said.exists(_.contains("call send Screen true Some(ByPerson)")) shouldBe true
        }
      }
    }
  }
}
