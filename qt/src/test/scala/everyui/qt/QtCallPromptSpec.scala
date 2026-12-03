package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** EveryUI's own ask for the camera and the microphone on Qt (everyui.render.QtCallPrompt: "Use your camera and
  * microphone?"), answered by the keys as a person answers it: the example's `--demo=call` with no room, its preview
  * alone, in an environment built from nothing with Chromium's fake devices (CallSpecs), under each renderer. Return as
  * it opens presses Allow, its default, drawn as the primary and with the focus (Voidcraft's Return only closed it: it
  * opened on Don't allow, which Return pressed), and the preview goes live; Escape presses Don't allow, its cancel, and
  * the preview says refused. */
class QtCallPromptSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  for (renderer <- QtOnDisplay.renderers) {
    s"EveryUI's ask for a call's devices under the $renderer renderer" should {
      def answered(name: String, key: String, ends: String): QtOnDisplay.Ran = {
        val dir = CallSpecs.fresh(new File("target/everyui-qt-call-prompt-spec/" + renderer + "-" + name).getAbsoluteFile)
        QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520"),
          List("until:[call] asking for the microphone and the camera:60", "wait:1", "key:" + key,
            "until:preview camera " + ends + ":30", "until:preview mic " + ends + ":30", "wait:1", "quit").mkString(";"),
          "1", dir, seconds = 150, renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
      }
      lazy val returned = answered("return", "Enter", "Live")
      lazy val escaped = answered("escape", "Escape", "Denied")
      def said(ran: QtOnDisplay.Ran): List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def clue(ran: QtOnDisplay.Ran): String = ran.lines.takeRight(40).mkString("\n")

      "let the devices on Return, which presses Allow" in {
        withClue(clue(returned)) {
          returned.code shouldBe 0
          returned.lines.exists(_.contains("until ran out")) shouldBe false
          said(returned).count(_.contains("[call] asking for")) shouldBe 1
          said(returned).exists(_.contains("preview camera Live")) shouldBe true
          said(returned).exists(_.contains("preview mic Live")) shouldBe true
          said(returned).exists(_.contains("call access camera MediaPermission(Granted")) shouldBe true
        }
      }
      "refuse them on Escape, which presses Don't allow" in {
        withClue(clue(escaped)) {
          escaped.code shouldBe 0
          escaped.lines.exists(_.contains("until ran out")) shouldBe false
          said(escaped).exists(_.contains("preview camera Denied(ByPerson)")) shouldBe true
          said(escaped).exists(_.contains("preview mic Denied(ByPerson)")) shouldBe true
        }
      }
    }
  }
}
