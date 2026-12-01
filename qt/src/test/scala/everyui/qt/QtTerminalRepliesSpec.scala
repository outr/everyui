package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A program in a terminal (the terminal demo's `--check=replies`, on an X display of the spec's own, QtOnDisplay) has
  * the terminal's replies to what it asks as it starts, as fish asks them, while it still waits for them: its
  * attributes (DA), its background colour (OSC 11) and the cursor's place (DSR), each within half a second, and nothing
  * after them. The program reads them from its input with a timeout, as fish does, and says how long each took. Once
  * with the terminal on view, once hidden (`--hidden=1`), as a terminal in a tab not in front is, and once after a
  * history holding the same queries was replayed (`--replay=1`, `Terminal.replay`), whose queries get no reply. */
class QtTerminalRepliesSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  for ((label, args) <- List("on view" -> Nil, "hidden" -> List("--hidden=1"), "after a replayed history" -> List("--replay=1"))) {
    s"A program in a terminal $label" should {
      lazy val ran = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=replies") ++ args, "", "1",
        new File("target/everyui-qt-terminal-replies-spec/" + label.replace(' ', '-')).getAbsoluteFile, seconds = 120)
      def said: String = ran.lines.filter(_.contains("replies")).mkString("\n")
      def reply(what: String): Option[String] =
        ran.lines.find(_.contains("[ui] replies " + what + " ")).map(_.split("replies " + what + " ").last.trim)

      "run to its end" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[ui] replies done")) shouldBe true
        }
      }
      for (what <- List("da", "osc11", "dsr")) s"have its $what reply within half a second" in {
        withClue(said) { reply(what).flatMap(_.toIntOption).exists(_ < 500) shouldBe true }
      }
      "hear nothing after the replies" in {
        withClue(said) {
          ran.lines.exists(_.contains("[ui] replies clean")) shouldBe true
          ran.lines.exists(_.contains("[ui] replies extra")) shouldBe false
        }
      }
      if (args.contains("--replay=1")) "send nothing for the queries in the history replayed" in {
        withClue(said) { ran.lines.exists(_.contains("[ui] replies stale")) shouldBe false }
      }
    }
  }
}
