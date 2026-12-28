package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** Monaco in an embed (the Monaco gallery's `--check=input`, on an X display of the spec's own, QtOnDisplay, at 1 and
  * 1.75 screen pixels to the window's) takes what a person gives it through the window: a click puts its caret where
  * it landed, words typed after it are in its text, an input method's composition is committed into it (its
  * candidates at its caret), and the wheel scrolls it. Each reaches it as the system's would,
  * handed to the window (`click`, `typein`, `ime`, `wheelat`), never to the editor directly. Alt+Left, Back through the app's
  * paths elsewhere (everyui.app.History), reaches the editor, which runs its own command on it and so steps nothing; a
  * mouse's back button over it still steps back (`keyin`, `side`: as the keyboard and the mouse hand them on). */
class QtMonacoInputSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // the editor's words as it starts: two hundred lines
  private val startLength = (1 to 200).map(i => "line " + i.toString).mkString("\n").length
  // (lines 20 pixels high, the glyph margin at the window's left: the mark on line 3 at 10, 50; the code lens above line 6
  // from 100 down, its words where line 6's begin)
  private val walk = List("until:monaco ready:120", "until:monaco marked:30", "activate", "wait:2",
    "log:pressing", "hover:300:300", "wait:0.5", "hover:10:50", "wait:0.5", "cursor", "wclick:10:50", "until:monaco margin GlyphMargin 3:15",
    "log:righting", "wclick:10:50:2", "until:true 1:15", "wait:0.5", "popup",
    "log:numbering", "wclick:40:30", "until:monaco margin LineNumbers 2:15",
    "log:lensing", "wclick:100:109", "until:monaco lens:15", "wait:0.5", "log:clicking", "click:300:200", "until:monaco caret:15",
    "wait:0.5", "log:typing", "typein:abc", "until:monaco value:15", "wait:0.5", "log:composing", "ime:ka:", "wait:0.5",
    "ime::KA", "wait:1", "log:wheeling", "wheelat:300:300:600",
    "until:monaco scroll:15", "wait:0.5", "log:alting", "keyin:ArrowLeft:4", "until:monaco alt-left:15", "wait:1",
    "log:siding", "side:0:300:200", "until:monaco path:15", "wait:0.5", "quit").mkString(";")

  for (scale <- List("1", "1.75")) {
    s"Monaco at a scale of $scale" should {
      lazy val ran = QtOnDisplay.run(SpecApps.monacoGallery, Seq("--check=input", "--assets=" + QtOnDisplay.assets),
        walk, scale, SpecTarget("everyui-qt-monaco-input-spec/" + scale).getAbsoluteFile)
      def said(from: String, what: String): List[String] =
        ran.after("[walk] log:" + from).filter(_.contains("[ui] monaco " + what + " ")).map(_.split("monaco " + what + " ").last)

      "run the check to its end" in {
        withClue(ran.lines.takeRight(40).mkString("\n")) {
          ran.code shouldBe 0
          ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
        }
      }
      "tell of a press in its margin, with the mark there, the hand over it and the place in the window" in {
        def margin(from: String): List[List[String]] = said(from, "margin").map(_.split(' ').toList)
        withClue(ran.lines.takeRight(60).mkString("\n")) {
          margin("pressing").head shouldBe List("GlyphMargin", "3", "10", "50", "false", "1")
          ran.after("[walk] log:pressing").exists(_.contains("[walk] cursor 13")) shouldBe true
          margin("righting").head shouldBe List("GlyphMargin", "3", "10", "50", "true", "1")
          margin("numbering").head shouldBe List("LineNumbers", "2", "40", "30", "false", "0")
          // each told once, and a press on the text or a lens not at all
          margin("pressing").size shouldBe 3
        }
      }
      "tell of a code lens pressed, and where" in {
        withClue(ran.lines.takeRight(60).mkString("\n")) { said("lensing", "lens") shouldBe List("Run-this-line 100 109") }
      }
      "put its caret where a click lands" in {
        val carets = said("clicking", "caret").map(_.split(' ').map(_.toInt))
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          carets.nonEmpty shouldBe true
          carets.head(0) should be > 1
        }
      }
      "take words typed" in {
        val values = ran.after("[walk] log:typing").takeWhile(l => !l.contains("[walk] log:composing"))
          .filter(_.contains("[ui] monaco value ")).map(_.split("monaco value ").last.toInt)
        withClue(ran.lines.takeRight(30).mkString("\n")) { values.lastOption shouldBe Some(startLength + 3) }
      }
      "take an input method's composition, its candidates at its caret" in {
        val values = ran.after("[walk] log:composing").takeWhile(l => !l.contains("[walk] log:wheeling"))
          .filter(_.contains("[ui] monaco value ")).map(_.split("monaco value ").last.toInt)
        val boxes = ran.after("[walk] log:composing").takeWhile(l => !l.contains("[walk] log:wheeling"))
          .filter(_.contains("[walk] ime ")).map(_.split("\\[walk\\] ime ").last.split(' ').map(_.toDouble))
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          values.lastOption shouldBe Some(startLength + 3 + 2)
          boxes.size shouldBe 2
          // the page takes an input method, and its caret is in the editor, near where the click put it
          boxes.foreach(b => b(0) shouldBe 1.0)
          boxes.last(1) should (be > 0.0 and be < 900.0)
          boxes.last(2) should (be > 100.0 and be < 400.0)
        }
      }
      "scroll by the wheel" in {
        val tops = said("wheeling", "scroll").map(_.toInt)
        withClue(ran.lines.takeRight(30).mkString("\n")) { tops.exists(_ > 0) shouldBe true }
      }
      "have Alt+Left where it wants it, and step back by a mouse's back button over it" in {
        val alt = ran.after("[walk] log:alting").takeWhile(l => !l.contains("[walk] log:siding"))
        withClue(ran.lines.takeRight(30).mkString("\n")) {
          alt.exists(_.contains("[ui] monaco alt-left")) shouldBe true
          alt.exists(_.contains("monaco path")) shouldBe false
          ran.after("[walk] log:siding").exists(_.contains("monaco path")) shouldBe true
        }
      }
    }
  }
}
