package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a call's pre-join step names its devices on Qt (everyui.render.QtCalls), as Voidcraft's does: the camera and the
  * microphone chosen, else the first listed (`MediaDevices`), else none. The example's `--demo=call` with no room, its
  * preview alone, in an environment built from nothing with Chromium's fake camera and microphone (CallSpecs), under
  * each renderer: let by the app (`--allow=1`), the preview live names Chromium's fake devices, not none; run again with
  * the let kept on the device (no ask: the permission told as the app starts, before the page has let anything), the
  * same; refused (`--refuse=1`), the preview says refused and names none, since nothing has been let to be named.
  * Voidcraft saw "none found" beside the fake camera's live picture: the devices were listed only as the permission
  * was first told, before the page had been let them, when Chromium lists them without ids. */
class QtCallDevicesSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  for (renderer <- QtOnDisplay.renderers) {
    s"A call's preview under the $renderer renderer" should {
      lazy val dir = CallSpecs.fresh(new File("target/everyui-qt-call-devices-spec/" + renderer).getAbsoluteFile)
      def preview(ends: String, args: String*): QtOnDisplay.Ran =
        QtOnDisplay.run(SpecApps.example, Seq("--demo=call", "--size=900x520") ++ args,
          List("until:preview camera " + ends + ":60", "until:preview mic " + ends + ":60", "wait:1", "quit")
            .mkString(";"), "1", dir, seconds = 120, renderer = renderer, env = _ => CallSpecs.env(dir), scratch = true)
      // let by the app, then the let kept on the device and nothing asked
      lazy val let = preview("Live", "--allow=1")
      lazy val kept = {
        let
        preview("Live")
      }
      lazy val refused = {
        kept
        CallSpecs.fresh(dir)
        preview("Denied", "--refuse=1")
      }
      def said(ran: QtOnDisplay.Ran): List[String] = ran.lines.filterNot(_.contains("[walk]"))
      def names(ran: QtOnDisplay.Ran): String =
        said(ran).filter(_.contains("call names ")).lastOption.map(l => l.substring(l.indexOf("call names ") + 11)).getOrElse("")
      def clue(ran: QtOnDisplay.Ran): String = ran.lines.takeRight(40).mkString("\n")

      "name the fake camera and microphone once the app lets them" in {
        withClue(clue(let)) {
          let.code shouldBe 0
          said(let).exists(_.contains("preview camera Live")) shouldBe true
          said(let).exists(_.contains("preview mic Live")) shouldBe true
          names(let) should include("camera=")
          names(let) should not include "camera=none"
          names(let) should not include "microphone=none"
        }
      }
      "name them as well with the let kept from before, nothing asked" in {
        withClue(clue(kept)) {
          kept.code shouldBe 0
          said(kept).exists(_.contains("[call] asking for")) shouldBe false
          said(kept).exists(_.contains("preview camera Live")) shouldBe true
          said(kept).exists(_.contains("preview mic Live")) shouldBe true
          names(kept) should include("camera=")
          names(kept) should not include "camera=none"
          names(kept) should not include "microphone=none"
        }
      }
      "say they were refused, and name none, once the app refuses them" in {
        withClue(clue(refused)) {
          refused.code shouldBe 0
          said(refused).exists(_.contains("preview camera Denied(ByPerson)")) shouldBe true
          said(refused).exists(_.contains("preview mic Denied(ByPerson)")) shouldBe true
          names(refused) shouldBe "camera=none microphone=none"
        }
      }
    }
  }
}
