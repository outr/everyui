package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A double-tap of a modifier is never seen across a character typed between its taps, however the character came:
  * Voidcraft binds Search Everywhere to Shift Shift, and typing `x&C` on Qt, Shift let go between the `&` and the `C`,
  * opened it and the `C` never reached the field. The example's `--demo=input` (InputDemo, with Shift Shift bound and
  * logged) as a program on an X display of the spec's own (QtOnDisplay), under each renderer, its walk handing the keys
  * and an input method's words to the window as the system does (`wkey`, `ime`). Each renderer: Shift, `&` and `C`
  * typed by keys into a field; the same with the `&` and the `C` an input method's words, which come with no key the app
  * hears (before, that ran the command); the same in a box of lines; and Shift, Shift alone still runs it. */
class QtDoubleTapSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def in(name: String, dx: Double): String = {
    val (l, t, w, h) = InputDemo.at(name)
    (if (dx >= 0) l + dx else l + w + dx).toString + ":" + (t + h / 2).toString
  }

  // Shift pressed and let go around each of `between` (a step each), as a person types two shifted characters
  private def shifted(between: String*): List[String] =
    between.toList.flatMap(step => List("wkey:Shift:8:1", step, "wkey:Shift:0:0"))

  private def walk: String = (List("until:input up:60", "activate", "wait:0.5",
    "log:keys", "wclick:" + in("field", -6), "wkey:End") ++ shifted("wkey:&:8", "wkey:C:8") ++ List("wait:0.5",
    "log:ime") ++ shifted("ime::&", "ime::C") ++ List("wait:0.5",
    "log:area", "wclick:" + in("code", -6), "wkey:End:1") ++ shifted("ime::&", "ime::C") ++ List("wait:0.5",
    "log:tap", "wclick:" + in("field", -6)) ++ shifted("wait:0.05", "wait:0.05") ++ List("wait:0.5",
    "log:end", "quit")).mkString(";")

  for (renderer <- QtOnDisplay.renderers) {
    s"A double-tap of Shift under the $renderer renderer" should {
      lazy val ran = {
        val dir = new File("target/everyui-qt-double-tap-spec/" + renderer).getAbsoluteFile
        QtOnDisplay.run(SpecApps.example, Seq("--demo=input", "--size=900x640"), walk, "1", dir, renderer = renderer)
      }
      // the lines logged after the walk's `log:<step>`, before the next `log:`
      def during(step: String): List[String] =
        ran.after("[walk] log:" + step).drop(1).takeWhile(l => !l.contains("[walk] log:"))
      def taps(step: String): Int = during(step).count(_.contains("input tapped Shift"))
      def last(step: String, name: String): Option[String] =
        during(step).filter(_.contains("input " + name + " value ")).lastOption
          .map(l => l.substring(l.indexOf(" value ") + 7))
      def clue: String = ran.lines.filter(l => l.contains("[walk]") || l.contains("input ")).mkString("\n")

      "not run across `&` and `C` typed by their keys, which reach the field" in withClue(clue) {
        ran.code shouldBe 0
        taps("keys") shouldBe 0
        last("keys", "field") shouldBe Some("alpha beta gamma&C")
      }
      "not run across `&` and `C` an input method commits, with no key the app hears" in withClue(clue) {
        taps("ime") shouldBe 0
        last("ime", "field") shouldBe Some("alpha beta gamma&C&C")
      }
      "not run across them in a box of lines" in withClue(clue) {
        taps("area") shouldBe 0
        last("area", "code") shouldBe Some("def main = 1&C")
      }
      "still run on Shift, Shift with nothing between" in withClue(clue) {
        taps("tap") shouldBe 1
        taps("end") shouldBe 0
      }
    }
  }
}
