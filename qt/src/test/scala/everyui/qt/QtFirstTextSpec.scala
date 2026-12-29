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
  * a person reads as broken (no text for seconds) on a loaded machine; the times are logged (`first text in <ms>`).
  * They hold what the program was given of that time (QtOnDisplay.Ran.share: a CPU it asked for and waited for is the
  * machine's time, not its own): by the clock alone a terminal took 6.3 s with 14 runs beside it.
  *
  * And again with the thread that draws kept busy as the guest loads (`--busy=150`: QtWalk.busy, 150 ms held a turn,
  * as an app's own work at launch holds it; the terminal's files not read ahead, so each is read as it is asked for):
  * the first text still within bounds (3 to 9 s for the terminal here, 5 to 15 for Monaco, each turn of the thread
  * held 150 ms and the machine loaded), no file read on that thread (QtWebGuests.served: Qt WebEngine asks there and a
  * reply is posted to it), and its longest stall from serving them, by its own CPU time, a millisecond or two where a
  * read held it up to 270 ms by the clock. */
class QtFirstTextSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private def ms(lines: List[String], what: String): Option[Long] =
    lines.find(_.contains("[ui] " + what + " ")).flatMap(l => l.substring(l.indexOf(what + " ") + what.length + 1).trim.toLongOption)

  private def timing(took: Option[Long], ran: QtOnDisplay.Ran): String = "first text in " + took.map(t => t.toString +
    " ms, " + math.round(t * ran.share) + " of them given").getOrElse("-")

  // what serving the files cost the drawing thread by the first text: files, ms together and the longest by the clock,
  // files read there, and its CPU together and the longest, in microseconds
  private def served(lines: List[String], what: String): Option[List[Long]] =
    lines.find(_.contains("[ui] " + what + " ")).map(l => l.substring(l.indexOf(what + " ") + what.length + 1).trim)
      .map(_.split(' ').toList.flatMap(_.toLongOption)).filter(_.size == 6)

  private def told(c: List[Long]): String =
    c(0).toString + " files, " + c(1).toString + " ms, longest " + c(2).toString + " ms by the clock, " + c(3).toString +
      " read there; its CPU " + c(4).toString + " us, longest " + c(5).toString + " us"

  /** The most CPU the drawing thread may spend hearing and answering a file, on average (a copy of what was read ahead, Monaco's
    * largest some 2.5 MB), in microseconds: its own running (Os.threadCpuNs), which a machine keeping the program from a
    * core does not add to, where the clock's figure for the same reached 24 to 73 ms (and 43 with the run held to half a
    * core). It took 1.0 to 2.8 ms here on both editions, the first file the most, loaded or not; reading a file there held
    * the thread 55 to 185 ms by the clock. What holds the reads off it is that none is read there.
    * The longest alone is told and not bounded, nor counted with the others: one file of 22 took 11.4 ms on a machine at a
    * load of 59, and one of 9 took 60 ms where the other eight took 4.2 together, as a pause of the program's own (its
    * collector's) falls in one file's time. What each file costs is in all of them. */
  private val stallMostUs = 5000L

  /** Whether `cost`'s files but the longest cost the thread no more than `stallMostUs` each, on average. */
  private def cheap(cost: List[Long]): Unit = {
    cost(0) should be > 1L
    cost(5) should (be >= 0L and be <= cost(4))
    cost(4) - cost(5) should be <= stallMostUs * (cost(0) - 1L)
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"The first text of a program's first web guest under the $renderer renderer" should {
      lazy val term = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=first"), "", "1",
        SpecTarget("everyui-qt-first-text-spec/terminal-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer,
        timed = "[ui] first text ")
      lazy val monaco = QtOnDisplay.run(SpecApps.monacoGallery, Seq("--check=input"), "until:monaco first:60;quit", "1",
        SpecTarget("everyui-qt-first-text-spec/monaco-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer,
        timed = "[ui] monaco first ")

      "show in a terminal within six seconds of the program's start" in {
        val took = ms(term.lines, "first text")
        info(timing(took, term))
        withClue(term.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get.toDouble * term.share should be < 6000.0
        }
      }
      "show in a Monaco editor within ten seconds of the program's start" in {
        val took = ms(monaco.lines, "monaco first")
        info(timing(took, monaco))
        withClue(monaco.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get.toDouble * monaco.share should be < 10000.0
        }
      }

      lazy val busyTerm = QtOnDisplay.run(SpecApps.terminalDemo, Seq("--check=first", "--busy=150", "--readahead=0"), "", "1",
        SpecTarget("everyui-qt-first-text-spec/terminal-busy-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer,
        timed = "[ui] first text ")
      lazy val busyMonaco = QtOnDisplay.run(SpecApps.monacoGallery, Seq("--check=input", "--busy=150"), "until:monaco first:60;quit", "1",
        SpecTarget("everyui-qt-first-text-spec/monaco-busy-" + renderer).getAbsoluteFile, seconds = 90, renderer = renderer,
        timed = "[ui] monaco first ")

      "show in a terminal within twenty seconds with the drawing thread busy, its files costing that thread next to nothing" in {
        val took = ms(busyTerm.lines, "first text")
        val cost = served(busyTerm.lines, "first served")
        info(timing(took, busyTerm) + ", served " +
          cost.map(told).getOrElse("-"))
        withClue(busyTerm.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get.toDouble * busyTerm.share should be < 20000.0
          cost.nonEmpty shouldBe true
          cheap(cost.get)
          cost.get(3) shouldBe 0L
        }
      }
      "show in a Monaco editor within thirty seconds with the drawing thread busy, its files costing that thread next to nothing" in {
        val took = ms(busyMonaco.lines, "monaco first")
        val cost = served(busyMonaco.lines, "monaco served")
        info(timing(took, busyMonaco) + ", served " +
          cost.map(told).getOrElse("-"))
        withClue(busyMonaco.lines.takeRight(30).mkString("\n")) {
          took.nonEmpty shouldBe true
          took.get.toDouble * busyMonaco.share should be < 30000.0
          cost.nonEmpty shouldBe true
          cheap(cost.get)
          cost.get(3) shouldBe 0L
        }
      }
    }
  }
}
