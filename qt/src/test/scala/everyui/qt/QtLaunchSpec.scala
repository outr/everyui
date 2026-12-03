package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A chat app's launch on Qt, as Voidcraft profiled its own: the example's `--demo=startup` (StartupDemo: a list of
  * conversations with their pictures, an answer in Markdown, the microphone asked about as the window is built, and a
  * web guest shown eight seconds after it), run as a program of its own on an X display of the spec's own (QtOnDisplay,
  * its environment made from nothing: no bus, no sound server), under each renderer, with `--measure=1`: the first
  * window's build (from Qt up to its loop), its first paint, and the drawing thread's turns (QtWalk's `turns`: each turn
  * of the loop from the first event it delivers to its asking for more), from the loop's start to three seconds after
  * the first paint, and then around the first web guest. Each run's numbers are logged (`launch ...`). */
class QtLaunchSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = new File("target/everyui-qt-launch-spec").getAbsoluteFile

  /** What a launch said: its build and its content's (ms), its first paint (ms after the process began), the
    * microphone's answer and how long it took, and the drawing thread's longest turn (ms) from the loop's start to three
    * seconds after the first paint, and around the first web guest. */
  case class Launch(build: Long, content: Long, painted: Long, microphone: Option[(Boolean, Long)], longest: Double,
                    embedLongest: Double, lines: List[String])

  private def launch(renderer: String, args: Seq[String] = Nil): Launch = {
    val pictures = LaunchPictures.write(new File(root, "pictures"), 24, 640)
    val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=startup", "--measure=1", "--size=1280x800", "--embed=8",
      "--pictures=" + pictures.getAbsolutePath) ++ args,
      "until:first paint:60;wait:3;turns;until:startup embed shown:60;wait:3;turns;quit", "1",
      new File(root, renderer), seconds = 120, renderer = renderer, env = _ => QtWebFileSpec.silent, scratch = true)
    withClue(ran.lines.takeRight(30).mkString("\n")) {
      ran.code shouldBe 0
      ran.lines.exists(_.contains("ran out")) shouldBe false
    }
    def number(pattern: String): Option[String] = ran.lines.flatMap(l => pattern.r.findFirstMatchIn(l).map(_.group(1)))
      .headOption
    val turns = ran.lines.filter(_.contains("[measure] turns ")).map(l => "longest ([0-9.]+)".r.findFirstMatchIn(l)
      .map(_.group(1).toDouble).getOrElse(-1.0))
    val heard = ran.lines.flatMap(l => "startup microphone (true|false) in ([0-9]+) ms".r.findFirstMatchIn(l)
      .map(m => (m.group(1).toBoolean, m.group(2).toLong))).headOption
    val l = Launch(number("first window built in ([0-9]+) ms").map(_.toLong).getOrElse(-1L),
      number("its content ([0-9]+) ms").map(_.toLong).getOrElse(-1L),
      number("first paint ([0-9]+) ms").map(_.toLong).getOrElse(-1L), heard, turns.headOption.getOrElse(-1.0),
      turns.lift(1).getOrElse(-1.0), ran.lines)
    info("launch build " + l.build + " ms (content " + l.content + "), first paint " + l.painted + " ms, microphone " +
      l.microphone.map(m => m._1.toString + " in " + m._2 + " ms").getOrElse("-") + ", longest turn " + l.longest +
      " ms, around the first guest " + l.embedLongest + " ms; " +
      ran.lines.filter(_.contains("[measure] turns")).map(_.split("\\[measure\\] ").last).mkString(" | "))
    l
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A chat app's launch under the $renderer renderer" should {
      lazy val first = launch(renderer)

      "be measured: its first window's build, its first paint, and the drawing thread's turns" in {
        withClue(first.lines.filter(_.contains("[measure]")).mkString("\n")) {
          first.build should be > 0L
          first.content should (be > 0L and be <= first.build)
          first.painted should be > 0L
          first.longest should be > 0.0
          first.embedLongest should be >= 0.0
        }
      }
      "answer whether the microphone records at once, Qt Multimedia's own answer coming in on a thread of its own" in {
        // before: 560 to 860 ms here, the drawing thread held while FFmpeg's backend asked every hardware decoder
        val known = first.lines.flatMap(l => "startup microphone known (true|false) after ([0-9]+) ms".r
          .findFirstMatchIn(l).map(m => (m.group(1).toBoolean, m.group(2).toLong))).headOption
        info("microphone answered in " + first.microphone.map(_._2.toString + " ms").getOrElse("-") +
          ", Qt Multimedia's own answer (" + known.map(_._1.toString).getOrElse("-") + ") after " +
          known.map(_._2.toString + " ms").getOrElse("-"))
        withClue(first.lines.filter(_.contains("startup")).mkString("\n")) {
          first.microphone.nonEmpty shouldBe true
          first.microphone.get._1 shouldBe true
          first.microphone.get._2 should be < 100L
          known.nonEmpty shouldBe true
          known.get._2 should be < 20000L
        }
      }
    }
  }
}
