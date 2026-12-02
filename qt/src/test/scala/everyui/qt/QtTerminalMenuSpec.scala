package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A right-click in a terminal on Qt, under each renderer: the terminal demo (TerminalDemo, which logs where its
  * terminal is, each secondary click and whether its menu is open a moment later) on an X display of the spec's own,
  * the secondary button pressed and released over the terminal through the window (QtWalk's `wclick`, as the system
  * hands a mouse's buttons), so Qt WebEngine's page fires its `contextmenu`. Before, nothing showed (Voidcraft's desktop
  * audit part 2, item 1: the web view keeps its own menu away). Now the click is heard where it was, in the terminal's
  * own coordinates, and EveryUI's own Menu is open over it with Copy (out of use: nothing is selected), Paste, Select
  * all and Clear; Escape closes it. */
class QtTerminalMenuSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  for (renderer <- QtOnDisplay.renderers) {
    s"A right-click in a terminal under the $renderer renderer" should {
      lazy val dir = new File("target/everyui-qt-terminal-menu-spec/" + renderer).getAbsoluteFile
      lazy val ran = QtOnDisplay.run(SpecApps.terminalDemo, Nil,
        List("until:terminal at:60", "wait:1", "log:click", "wclick:300:320:2", "wait:0.8", "log:close", "wkey:Escape",
          "wait:0.5", "quit").mkString(";"), "1", dir, seconds = 120, renderer = renderer)
      def said(what: String): Option[String] =
        ran.lines.find(_.contains("[ui] terminal " + what + " ")).map(_.split("terminal " + what + " ", 2).last.trim)
      def clue: String = ran.lines.takeRight(40).mkString("\n")

      "run to its end" in {
        withClue(clue) { ran.code shouldBe 0 }
      }
      "be heard where it was, in the terminal's own coordinates, with nothing selected" in {
        withClue(clue) {
          val at = said("at").getOrElse("").split(' ').toList.flatMap(_.toIntOption)
          at should have size 2
          val heard = said("secondary").getOrElse("").split(' ').toList
          heard should have size 4
          math.abs(heard(0).toInt - (300 - at(0))) should be <= 1
          math.abs(heard(1).toInt - (320 - at(1))) should be <= 1
          heard.drop(2) shouldBe List("false", "0")
        }
      }
      "open EveryUI's menu there, with its four entries" in {
        withClue(clue) { said("menu") shouldBe Some("open Copy(off),Paste,Select all,Clear") }
      }
    }
  }
}
