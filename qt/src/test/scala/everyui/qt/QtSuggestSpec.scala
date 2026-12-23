package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Right takes a rich composer's suggestion wherever letters reach its field, as Voidcraft's desktop (0.1.104, 2026-12)
  * now and then did not: letters were typed and Right did nothing until the conversation was left and come back to. The
  * example's `--demo=suggest` (SuggestDemo) on an X display of the spec's own, everything handed to the window as the
  * system hands it: a message sent, a reply begun and done, a suggestion offered and taken by Right, over and over, and
  * the same with something between that moves the platform's focus or could: the window left while the reply came and
  * come back to; Send pressed by the mouse; Right pressed before the suggestion came; an input method's words given up
  * with nothing committed; a scrollbar's thumb dragged; a dialog opened by the mouse, its field typed in, and closed
  * (the click took the caret from the composer, and nothing gave it back); the composer out of use for a turn; the page
  * pressed while the window was behind. The first round types into a field focused before its window was shown, which
  * the window's own focus was put over as the loop began. After each, with the suggestion showing, a letter is typed
  * and taken off, so the field is known to have the platform's focus, before Right. Under each renderer. */
class QtSuggestSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  // a round: what sends its message, what happens while its reply comes and after it, by the words each waits for
  private case class Round(name: String, byMouse: Boolean = false, during: List[String] = Nil, after: List[String] = Nil,
                           letters: Boolean = true)

  private def said(what: String): String = "until:suggest " + what + ".:15"
  private def at(p: (Int, Int), dx: Int = 0, dy: Int = 0): String = (p._1 + dx).toString + ":" + (p._2 + dy).toString

  private val rounds: List[Round] = List(
    Round("after a reply", letters = false),
    Round("after a second", letters = false),
    Round("after a third"),
    Round("with the window left while the reply came and come back to",
      during = List("away", said("behind 1")), after = List("back", said("front 2"))),
    Round("with Send pressed by the mouse", byMouse = true),
    Round("with Right pressed before the suggestion came", after = List("wkey:ArrowRight", "wkey:ArrowRight"),
      letters = false),
    Round("with a composition ended and nothing committed", after = List("ime:kana:", "imeoff"), letters = false),
    Round("with a scrollbar's thumb dragged",
      after = List("wdrag:" + at(SuggestDemo.thumb) + ":" + at(SuggestDemo.thumb, dy = 40), said("dragged 1"))),
    Round("with a dialog's field typed in and the dialog closed", after = List("wclick:" + at(SuggestDemo.opener, 12, 12),
      said("opened 1"), "typein:q", "wkey:Escape", said("closed 1"))),
    Round("with the composer out of use for a turn", after = List("key:F7", said("used 1"))),
    Round("with the page pressed while the window was behind, and then the field",
      during = List("away", said("behind 2"), "wclick:60:600"),
      after = List("back", said("front 3"), "wclick:450:120")))

  private def steps(r: Round, n: Int): List[String] = {
    val letter = ('a' + n).toChar.toString
    List("log:round " + n + ".", "typein:word" + letter, said("text word>word" + letter)) ++
      List(if (r.byMouse) "wclick:" + at(SuggestDemo.send) else "wkey:Enter", said("sent word" + letter), "key:F5",
        said("busy " + n)) ++ r.during ++ List("key:F5", said("idle " + n)) ++ r.after ++
      List("key:F6", said("offered " + n)) ++
      (if (r.letters) List("typein:" + letter, said("text >" + letter), "wkey:Backspace", said("text " + letter + ">"))
        else Nil) ++
      List("wkey:ArrowRight", said("took Next " + n), "wkey:Enter", said("sent Next " + n))
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A rich composer's suggestion under the $renderer renderer" should {
      lazy val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=suggest", "--size=900x640", "--assets=" + QtOnDisplay.assets),
        (List("activate", said("front 1")) ++ rounds.zipWithIndex.flatMap((r, i) => steps(r, i + 1)) ++
          List("log:end", "quit")).mkString(";"), "1", SpecTarget("everyui-qt-suggest-spec/" + renderer).getAbsoluteFile,
        seconds = 420, renderer = renderer)
      def clue: String = ran.lines.takeRight(60).mkString("\n")

      rounds.zipWithIndex.foreach { (r, i) =>
        s"be taken by Right ${r.name}" in withClue(clue) {
          val n = i + 1
          val lines = ran.after("[walk] log:round " + n + ".").drop(1)
            .takeWhile(l => !l.contains("[walk] log:"))
          lines should not be empty
          lines.filter(_.contains("ran out")) shouldBe Nil
          lines.exists(_.contains("suggest took Next " + n + ".")) shouldBe true
        }
      }
      "leave the walk run to its end" in withClue(clue) {
        ran.code shouldBe 0
        ran.lines.exists(_.contains("[walk] log:end")) shouldBe true
      }
    }
  }
}
