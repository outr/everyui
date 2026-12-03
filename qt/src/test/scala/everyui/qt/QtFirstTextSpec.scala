package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** How long the first terminal and the first Monaco editor of a program take to show their first text on Qt, under
  * each renderer, each the program's first web guest (so Qt WebEngine starts for it): the terminal demo's
  * `--check=first` (TerminalFirstCheck: a line written at once, logged once the engine holds it and a frame has drawn
  * it) and the Monaco gallery's `--check=input` (MonacoInputCheck's `monaco first`: the editor made and a frame on),
  * each measured from the program's start, on an X display of the spec's own. Voidcraft's first terminal and first
  * editor after a launch were slow to draw (desktop audit part 2, item 5); the guests' first files are now read ahead
  * as their embed is made, before Qt WebEngine starts (QtWebGuests.readAhead). The bounds hold the time well under what
  * a person reads as broken (no text for seconds) on a loaded machine; the times are logged (`first text in <ms>`). */
class QtFirstTextSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private def ms(lines: List[String], what: String): Option[Long] =
    lines.find(_.contains("[ui] " + what + " ")).flatMap(l => l.substring(l.indexOf(what + " ") + what.length + 1).trim.toLongOption)

  for (renderer <- QtOnDisplay.renderers) {
    s"The first text of a program's first web guest under the $renderer renderer" should {
      lazy val term = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=first"), "", "1",
        new File("target/everyui-qt-first-text-spec/terminal-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer)
      lazy val monaco = QtOnDisplay.run(SpecApps.monacoGallery, Seq("--check=input"), "until:monaco first:60;quit", "1",
        new File("target/everyui-qt-first-text-spec/monaco-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer)

      "show in a terminal within six seconds of the program's start" in {
        val took = ms(term.lines, "first text")
        info("first text in " + took.map(_.toString + " ms").getOrElse("-"))
        withClue(term.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get should be < 6000L
        }
      }
      "show in a Monaco editor within ten seconds of the program's start" in {
        val took = ms(monaco.lines, "monaco first")
        info("first text in " + took.map(_.toString + " ms").getOrElse("-"))
        withClue(monaco.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get should be < 10000L
        }
      }
    }
  }
}
