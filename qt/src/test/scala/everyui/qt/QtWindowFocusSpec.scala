package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A field keeps the focus while its window has not the system's (Matt's ruling of 2026-12-01: the web focuses like the
  * web): Alt+Tab to another app and back, and what is typed lands in the field, the caret where it was. The example's
  * `--demo=input` (InputDemo) as a program on a display of the spec's own (QtOnDisplay), drawn by raster and by quick,
  * another window put in front and taken away again (`away`, `back`: `eui_test_window_away`), every key handed to the
  * window as the system hands it. */
class QtWindowFocusSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val walk: String = {
    val (l, t, w, h) = InputDemo.at("field")
    val at = (l + w - 6).toString + ":" + (t + h / 2).toString
    List("until:input up:60", "activate", "wait:0.5", "wclick:" + at, "wkey:End", "typein:a", "wait:0.3", "focus",
      "log:away", "away", "wait:0.6", "focus", "log:back", "back", "wait:0.6", "focus", "log:typed", "typein:Z",
      "wait:0.3", "log:end", "quit").mkString(";")
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A field drawn by $renderer" should {
      lazy val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=input", "--size=900x640", "--assets=" + QtOnDisplay.assets),
        walk, "1", new File("target/everyui-qt-window-focus-spec/" + renderer).getAbsoluteFile, renderer = renderer)
      def phase(name: String): List[String] =
        ran.after("[walk] log:" + name).drop(1).takeWhile(l => !l.contains("[walk] log:"))
      lazy val field: String = ran.lines.find(_.contains("[ui] input ids ")).toList
        .flatMap(_.split("input ids ", 2).last.split(' ')).collectFirst { case s if s.startsWith("field=") => s.drop(6) }
        .getOrElse("none")
      def focus(name: String): List[String] =
        phase(name).filter(_.contains("[walk] focus ")).map(_.split("\\[walk\\] focus ", 2).last)
      def clue: String = ran.lines.takeRight(40).mkString("\n")

      "keep the focus while another app's window is in front, and take what is typed once its own is back" in
        withClue(clue) {
          ran.code shouldBe 0
          focus("away") shouldBe List(field + " 0")
          focus("back") shouldBe List(field + " 1")
          phase("typed").filter(_.contains("[ui] input field value ")).map(_.split("field value ", 2).last) shouldBe
            List("alpha beta gammaaZ")
        }
    }
  }
}
