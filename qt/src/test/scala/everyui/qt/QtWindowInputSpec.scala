package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** What a person does at the window reaches the app alike whichever renderer draws it (DESIGN.md: "Input and editing on
  * Quick"): the example's `--demo=input` (InputDemo) run on an X display of the spec's own (QtOnDisplay) drawn by raster
  * and by Qt Quick, at 1 and 1.75 screen pixels to the window's, its walk handing everything to the window on the screen
  * as the system hands it (`eui_test_window_*`: the pointer's buttons, moves and double and triple clicks, a mouse's
  * side buttons, files dropped, the wheel's notches, a finger, the keys and an input method), never to a widget or the layer directly.
  * Each renderer: the pointer's down, up, click, enter, leave and menu on a card, its cursor; Back and Forward by the
  * side buttons and by Alt+Left and Alt+Right, which a field keeps; typing, undo and redo, selection by a double and a
  * triple click and a drag, copy, cut, paste through the program's offer by the keys and by the context menu (opened
  * where it was clicked); an input method's preedit and commit, its candidates put at the caret; a password field and a
  * read-only one; Tab; a box of code; the wheel's notches over a box of lines (its words first) and a page; a finger's
  * drag over its words and a tap on a field; the thin bar shown while the pointer is over the box. Then what quick shows
  * of the editors against what raster shows: a field's words and selection, the box of lines with its thin bar, the
  * caret blinking. */
class QtWindowInputSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def box(name: String): (Double, Double, Double, Double) = InputDemo.at(name)
  private def mid(name: String): String = {
    val (l, t, w, h) = box(name)
    (l + w / 2).toString + ":" + (t + h / 2).toString
  }
  // a point in a part, `dx` in from its left (or from its right where below 0), at its middle's height
  private def in(name: String, dx: Double): String = {
    val (l, t, w, h) = box(name)
    (if (dx >= 0) l + dx else l + w + dx).toString + ":" + (t + h / 2).toString
  }

  // a file to drop
  private lazy val dropped: File = {
    val f = SpecTarget("everyui-qt-window-input-spec/dropped.txt").getAbsoluteFile
    f.getParentFile.mkdirs()
    java.nio.file.Files.write(f.toPath, "dropped".getBytes("UTF-8"))
    f
  }

  // (a tenth of a second between its steps, a quarter round the shots of a blinking caret, whose waits are held to its
  // blink: what a step does is done on the app's own thread, before the next step's turn; what comes later, by a timer or
  // a frame, has a wait of its own)
  private def walk(dir: File): String = {
    def shot(name: String): String = "screen:" + new File(dir, name + ".png")
    List(
      "until:input up:60", "activate", "wait:0.5", "handle", "pace:0.1",
      "log:card", "hover:" + mid("card"), "wait:0.3", "cursor", "wclick:" + mid("card"), "wclick:" + mid("card") + ":2",
      "hover:" + in("page", 480), "leave", "hover:880:600", "cursor",
      "log:offcard", "wdrag:" + mid("card") + ":" + in("page", 480), "wait:0.4",
      "log:drop", "drop:" + mid("card") + ":" + dropped.getAbsolutePath, "wait:0.3",
      "log:side", "wclick:" + mid("card") + ":4", "wait:0.3", "wclick:" + mid("card") + ":5",
      "log:alt", "wclick:" + mid("card"), "wkey:ArrowLeft:4", "wait:0.3", "wkey:ArrowRight:4",
      "log:field", "wclick:" + in("field", -6), "hover:" + in("field", -6), "wait:0.3", "cursor", "focus",
      "wkey:End", "typein:X", "wait:0.3", "wkey:z:1", "wait:0.3", "wkey:z:9",
      "pace:0.25",
      "log:blink", shot("blink1"), "wait:0.3", shot("blink2"), "wait:0.3", shot("blink3"), "wait:0.3", shot("blink4"),
      "log:alt-field", "wkey:ArrowLeft:4", "wait:0.3",
      "log:double", "wdclick:" + in("field", 6), "wait:0.3", shot("selected1"), "wait:0.35", shot("selected2"), "wait:0.35",
      shot("selected3"),
      "log:triple", "wtclick:" + in("field", 6), "wait:0.3",
      "pace:0.1",
      "log:copy", "wkey:c:1", "wait:0.3", "selected",
      "log:drag", "wdrag:" + in("field", 4) + ":" + in("field", 120), "wait:0.3",
      "log:menu", "wclick:" + in("field", 150) + ":2", "wait:0.6", "popup", "wkey:p", "wait:0.5", "popup",
      "log:paste", "focus", "wkey:a:1", "wkey:v:1", "wait:0.3",
      "log:cut", "wkey:a:1", "wkey:x:1", "wait:0.3", "selected",
      "log:ime", "wclick:" + in("field", -6), "typein:ab", "ime:kana:", "wait:0.3", "ime::KANA", "wait:0.3",
      "log:secret", "wclick:" + in("secret", -6), "typein:pw", "wait:0.3",
      "log:readonly", "wclick:" + in("readonly", -6), "typein:zz", "wdclick:" + in("readonly", 6), "wait:0.3",
      "log:tab", "wclick:" + in("field", -6), "wkey:Tab", "wait:0.3", "focus", "wkey:Tab:8", "wait:0.3", "focus",
      "log:code", "wclick:" + in("code", -6), "wkey:End:1", "typein:+2", "wait:0.3",
      "log:words", "notchat:" + mid("area") + ":1", "wait:0.6",
      "log:finger", "touch:" + in("area", 150) + ":" + (box("area")._1 + 150) + ":" + (box("area")._2 + 20), "wait:0.6",
      "pace:0.25",
      "log:bar", "leave", "wait:1.2", "hover:" + mid("area"), "wait:0.4", shot("bar1"), "wait:0.35", shot("bar2"), "wait:0.35",
      shot("bar3"), "leave", "wait:1.5",
      "pace:0.1",
      "log:tap", "touch:" + in("field", -6), "wait:0.3", "focus",
      "log:page", "notchat:" + in("page", 470) + ":1", "wait:0.8",
      "log:end", "quit").mkString(";")
  }

  private def pixels(f: File): (Array[Int], Int, Int) = QtOnDisplay.decode(f)

  for (scale <- List("1", "1.75")) {
    lazy val runs: Map[String, (QtOnDisplay.Ran, File)] = QtOnDisplay.renderers.map { renderer =>
      val dir = SpecTarget("everyui-qt-window-input-spec/" + scale + "-" + renderer).getAbsoluteFile
      Option(dir.listFiles()).toList.flatten.filter(_.getName.endsWith(".png")).foreach(_.delete())
      renderer -> (QtOnDisplay.run(SpecApps.example, Seq("--demo=input", "--size=900x640", "--assets=" + QtOnDisplay.assets),
        walk(dir), scale, dir, renderer = renderer), dir)
    }.toMap

    for (renderer <- QtOnDisplay.renderers) {
      s"Input drawn by $renderer at a scale of $scale" should {
        lazy val ran = runs(renderer)._1
        // what the demo logged of `what` in a phase of the walk (its `log:` step to the next)
        def phase(name: String): List[String] =
          ran.after("[walk] log:" + name).drop(1).takeWhile(l => !l.contains("[walk] log:"))
        def said(name: String, what: String): List[String] =
          phase(name).filter(_.contains("[ui] input " + what + " ")).map(_.split("input " + what + " ", 2).last)
        def walked(name: String, what: String): List[String] =
          phase(name).filter(_.contains("[walk] " + what + " ")).map(_.split("\\[walk\\] " + what + " ", 2).last)
        def clue: String = ran.lines.takeRight(80).mkString("\n")
        // the editors' nodes, as the demo logged them, by name
        lazy val ids: Map[String, String] = ran.lines.find(_.contains("[ui] input ids ")).toList
          .flatMap(_.split("input ids ", 2).last.split(' ')).map(_.split('=')).collect { case Array(n, id) => id -> n }.toMap
        // what had the keyboard's focus at each `focus` step of a phase, by name, and whether the window was active
        def focused(name: String): List[String] = walked(name, "focus").map(_.split(' ')).collect {
          case Array(id, active) => ids.getOrElse(id, "node " + id) + (if (active == "1") "" else " (inactive)")
        }

        "run the walk to its end" in {
          withClue(clue) {
            ran.code shouldBe 0
            ran.lines.exists(_.contains("[walk] until ran out")) shouldBe false
            ran.lines.exists(_.contains("[walk] log:end")) shouldBe true
          }
        }
        "name its window to the portal by its id" in withClue(clue) {
          ran.lines.exists(_.matches(".*\\[walk\\] handle x11:[0-9a-f]+")) shouldBe true
        }
        "tell a card the pointer's enter, down, up, click and menu, and show its cursor" in withClue(clue) {
          val card = said("card", "card").map(_.split(' ').head)
          card should contain inOrder ("enter", "down", "up", "click")
          card should contain ("menu")
          card should contain ("leave")
          walked("card", "cursor") shouldBe List("13", "0")
        }
        "tell a card the pointer has left it as a drag off it is let go, not with the next move" in withClue(clue) {
          // (raster's window makes the enter and leave a drag held back as its last button is released; quick's hands
          // the release on to raster's widgets, which made them only with the next move)
          said("offcard", "card").map(_.split(' ').head) should contain ("leave")
        }
        "take files dropped from a file manager" in withClue(clue) {
          said("drop", "card").filter(_.startsWith("dropped")) shouldBe List("dropped dropped.txt")
          said("drop", "card") should contain ("over true")
        }
        "step back and forward by a mouse's side buttons" in withClue(clue) {
          said("side", "path") shouldBe List("/input/a", "/input/b")
        }
        "step back and forward by Alt+Left and Alt+Right where nothing keeps them" in withClue(clue) {
          said("alt", "path") shouldBe List("/input/a", "/input/b")
        }
        "focus a field by a click, show its I-beam, and type, undo and redo in it" in withClue(clue) {
          walked("field", "cursor") shouldBe List("4")
          focused("field") shouldBe List("field")
          said("field", "field value") shouldBe List("alpha beta gammaX", "alpha beta gamma", "alpha beta gammaX")
        }
        "leave Alt+Left to a field that has the focus" in withClue(clue) {
          said("alt-field", "path") shouldBe Nil
        }
        "select a word by a double click, all by a triple, and a part by a drag" in withClue(clue) {
          said("double", "field selected").lastOption shouldBe Some("0 5")
          said("triple", "field selected").lastOption shouldBe Some("0 17")
          val dragged = said("drag", "field selected").lastOption.map(_.split(' ').map(_.toInt))
          dragged.map(_(0)) shouldBe Some(0)
          dragged.map(_(1)).getOrElse(0) should (be > 0 and be < 17)
        }
        "copy, paste through the program's offer by the context menu and the keys, and cut" in withClue(clue) {
          walked("copy", "clipboard:") shouldBe List("alpha beta gammaX")
          val popups = walked("menu", "popup").map(_.split(' ').map(_.toInt))
          popups.size shouldBe 2
          popups.head(0) shouldBe 1
          // opened where it was clicked
          val (cx, cy) = (box("field")._1 + 150, box("field")._2 + box("field")._4 / 2)
          popups.head(1).toDouble shouldBe cx +- 3.0
          popups.head(2).toDouble shouldBe cy +- 3.0
          popups.head(3) should be >= 4
          popups(1)(0) shouldBe 0
          said("menu", "pasted") shouldBe List("alpha beta gammaX")
          // the field kept the keyboard under its menu
          focused("paste") shouldBe List("field")
          said("paste", "pasted") shouldBe List("alpha beta gammaX")
          said("paste", "field value").lastOption shouldBe Some("ALPHA BETA GAMMAX")
          said("cut", "field value").lastOption shouldBe Some("")
          walked("cut", "clipboard:") shouldBe List("ALPHA BETA GAMMAX")
        }
        "take an input method's preedit and commit, its candidates at the caret" in withClue(clue) {
          val values = said("ime", "field value")
          values.lastOption shouldBe Some("abKANA")
          values.exists(_.contains("kana")) shouldBe false
          val boxes = walked("ime", "ime").map(_.split(' ').map(_.toDouble))
          boxes.size shouldBe 2
          val (l, t, w, h) = box("field")
          for (b <- boxes) {
            b(0) shouldBe 1.0
            b(1) should (be >= l and be <= l + w)
            b(2) should (be >= t - 1 and be <= t + h)
            b(4) should be > 8.0
          }
          // the caret at the preedit's end, then past the words committed
          boxes(1)(1) should be > boxes(0)(1) - 1
        }
        "type into a password field, and not into a read-only one, which still selects" in withClue(clue) {
          said("secret", "secret value") shouldBe List("1", "2")
          said("readonly", "readonly value") shouldBe Nil
          said("readonly", "readonly selected").lastOption shouldBe Some("0 5")
        }
        "move the focus by Tab and Shift+Tab" in withClue(clue) {
          focused("tab") shouldBe List("secret", "field")
        }
        "type into a box of code" in withClue(clue) {
          said("code", "code value").lastOption shouldBe Some("def main = 1+2")
        }
        "scroll a box of lines' words by a wheel's notch, not the page" in withClue(clue) {
          val last = said("words", "scrolled").lastOption.map(_.split(' '))
          last.map(_(0).toInt).getOrElse(0) should be > 0
          last.map(_(2)) shouldBe Some("0")
        }
        "scroll its words by a finger's drag, choosing none of them" in withClue(clue) {
          val before = said("words", "scrolled").lastOption.map(_.split(' ')(0).toInt).getOrElse(0)
          val after = said("finger", "scrolled").lastOption.map(_.split(' ')(0).toInt).getOrElse(0)
          after should be > before
        }
        "show its thin bar while the pointer is over it" in withClue(clue) {
          val bars = said("bar", "scrolled").map(_.split(' ').last)
          bars should contain inOrder ("1", "0")
        }
        "focus a field by a finger's tap" in withClue(clue) {
          focused("tap") shouldBe List("field")
        }
        "scroll the page by a notch beside the box" in withClue(clue) {
          said("page", "scrolled").lastOption.map(_.split(' ')(2).toInt) shouldBe Some(120)
        }
        "blink the focused field's caret" in {
          val dir = runs(renderer)._2
          val (l, t, w, h) = box("field")
          val shots = (1 to 4).map(i => pixels(new File(dir, "blink" + i + ".png")))
          val s = shots.head._2 / 900.0
          def region(p: (Array[Int], Int, Int)): Seq[Int] =
            for (y <- (t * s).toInt until ((t + h) * s).toInt; x <- (l * s).toInt until ((l + w) * s).toInt)
              yield p._1(y * p._2 + x)
          shots.map(region).distinct.size should be >= 2
        }
      }
    }

    s"What quick shows of the editors at a scale of $scale" should {
      def region(renderer: String, shot: String, name: String): (Array[Int], Int, Int) = {
        val (px, w, _) = pixels(new File(runs(renderer)._2, shot + ".png"))
        val s = w / 900.0
        val (l, t, bw, bh) = box(name)
        val (x0, y0, x1, y1) = ((l * s).toInt, (t * s).toInt, ((l + bw) * s).toInt, ((t + bh) * s).toInt)
        val out = for (y <- y0 until y1; x <- x0 until x1) yield px(y * w + x)
        (out.toArray, x1 - x0, y1 - y0)
      }
      // (each against the raster shot of the same moment of the caret's blink: three a third of a blink apart take both)
      def blinking(shot: String, name: String): Unit = {
        val drawn = (1 to 3).map(i => region("raster", shot + i, name))
        for (i <- 1 to 3) {
          val quick = region("quick", shot + i, name)
          val against = drawn.map(r => QtPixels.unlike(r, quick))
          withClue(shot + i + ": " + against.minBy(_.size)) { against.exists(_.isEmpty) shouldBe true }
        }
      }
      "be raster's: a field's words, its selection and its caret" in blinking("selected", "field")
      "be raster's: a box of lines scrolled, with its thin bar" in blinking("bar", "area")
    }
  }
}
