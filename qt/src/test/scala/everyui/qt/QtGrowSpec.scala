package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A box of lines that grows with its lines (a Composer's, a growing TextArea, a RichTextEditor's Markdown TextArea)
  * shows every line until it is at its most, and past it scrolls with the caret's line in view: Voidcraft on 0.1.79 (Qt,
  * the JVM edition) saw Shift+Enter in the Composer grow the box only part way, and then its words scroll inside it, the
  * first line out of view and a bar beside them; and on 0.1.80's master its email reply (a RichTextEditor, minHeight
  * 72, maxHeight 700) grown a line short, "one" scrolled out after three lines, each line measured a little shorter
  * than the field draws it. The example's `--demo=grow` (GrowDemo: a Composer and a growing TextArea typed into, and a
  * Composer and a growing TextArea given a draft one line longer at a time; with `--grow=tall` growing to 700 over 40
  * lines, a RichTextEditor typed into and given drafts beside them) as a program on an X display of the spec's own
  * (QtOnDisplay), under each renderer, at 1 and 1.5 of the screen's pixels to the window's (and the tall boxes at 1.25,
  * 1.5 and 1.75, where a line's height is a fraction of a pixel; at 1 too under quick), its walk typing the lines
  * (Shift+Enter in the Composer, Enter in the others) as the keyboard sends them. Each box at each line count: under its
  * most, every line shows (its words no taller than what shows, nothing for Qt to scroll, its words scrolled 0, no bar
  * of Qt's or thin one) and it reaches its most within the lines given; at its most with more lines than show, the
  * caret's line in view, Qt's own bar never shown, and the typed boxes scrolled to their last line. */
class QtGrowSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // the lines typed into the box `name` at the window's point `x`, `y`: the first, then each after a new line made by
  // `enter`, once the box has settled at the last (GrowDemo says so, looking at it on its own loop), and after every
  // eighth a while more (GrowDemo.held), for what a line does late. (The first is given a while by itself: an empty box
  // is settled at one line already.)
  private def typed(name: String, lines: Int, x: Double, y: Double, enter: String): List[String] = {
    def settled(n: Int): List[String] = "until:grow " + name + " settled at " + n + " lines:60" ::
      (if (GrowDemo.held(n)) List("wait:" + GrowDemo.rest) else Nil)
    List("wclick:" + x + ":" + y, "wait:0.3", "typein:line 1", "wait:" + GrowDemo.rest) ++
      (2 to lines).toList.flatMap(i => List(enter, "typein:line " + i) ++ settled(i))
  }

  private def walk(tall: Boolean): String = {
    val lines = if (tall) 40 else 16
    val first = List("until:grow up:60", "activate", "wait:0.5", "until:grow restored:60", "pace:0.02", "log:composer")
    val typing = if (tall)
      typed("composer", lines, 100.0, 40.0, "wkey:Enter:8") ++ List("log:area") ++ typed("area", lines, 303.0, 40.0, "wkey:Enter") ++
        List("log:rich") ++ typed("rich", lines, 506.0, 40.0, "wkey:Enter")
    else typed("composer", lines, 200.0, 40.0, "wkey:Enter:8") ++ List("log:area") ++ typed("area", lines, 200.0, 360.0, "wkey:Enter")
    (first ++ typing ++ List("wait:1.0", "log:end", "quit")).mkString(";")
  }

  /** A box's state as the demo logged it. */
  private case class State(n: Int, h: Int, max: Boolean, range: Int, scrolled: Int, qtbar: Boolean, thin: Boolean,
                           fits: Boolean, caret: Boolean, spill: Int)

  private val runs: Seq[(Boolean, String, String)] =
    QtOnDisplay.renderers.flatMap(r => Seq("1", "1.5").map(s => (false, r, s))) ++
      QtOnDisplay.renderers.flatMap(r => (if (r == "quick") Seq("1", "1.25", "1.5", "1.75") else Seq("1.25", "1.75"))
        .map(s => (true, r, s)))

  for ((tall, renderer, scale) <- runs) {
    val lines = if (tall) 40 else 16
    val most = if (tall) 700 else 200
    val what = if (tall) "a reply's boxes growing to 700" else "a box of lines that grows"
    s"In $what, under the $renderer renderer at $scale, it" should {
      lazy val ran = {
        val dir = SpecTarget(s"everyui-qt-grow-spec/${if (tall) "tall-" else ""}$renderer-$scale").getAbsoluteFile
        QtOnDisplay.run(SpecApps.example, Seq("--demo=grow") ++ (if (tall) Seq("--grow=tall", "--size=1240x760")
          else Seq("--size=1240x700")), walk(tall), scale, dir, renderer = renderer)
      }
      // each line count's last state, for the box `name`
      // (what it logged before the walk quit: a box hidden as the app ends has nothing to scroll and no caret in view)
      def states(name: String): Map[Int, State] =
        ran.lines.takeWhile(!_.contains("[walk] quit")).filter(_.contains("grow " + name + " n ")).map { l =>
        val w = l.substring(l.indexOf("grow " + name + " n ") + ("grow " + name + " ").length).trim.split(' ')
        def at(key: String): Int = w(w.indexOf(key) + 1).toInt
        State(at("n"), at("h"), at("max") == 1, at("range"), at("scrolled"), at("qtbar") == 1, at("thin") == 1,
          at("fits") == 1, at("caret") == 1, at("spill"))
      }.groupBy(_.n).view.mapValues(_.last).toMap
      def clue: String = ran.lines.filter(l => l.contains("[walk]") || l.contains("grow ")).mkString("\n")

      val names = List("composer", "area", "composerDraft", "areaDraft") ++ (if (tall) List("rich", "richDraft") else Nil)
      for (name <- names) {
        s"show every line of the $name until it is at its most, and keep its caret's line in view past it" in
          withClue(clue) {
            ran.code shouldBe 0
            val all = states(name)
            all.keySet shouldBe (1 to lines).toSet
            val under = all.values.filterNot(_.max).toList
            val over = all.values.filter(s => s.max && !s.fits).toList
            // lines enough to come just under its most, and then past it
            under.map(_.n).max should be >= (if (tall) 20 else 5)
            over should not be empty
            under.foreach { s =>
              withClue(s"at ${s.n} lines: ") {
                // its words no taller than what shows (to a hundredth of a pixel), nothing scrolled
                (s.range, s.scrolled, s.qtbar, s.thin, s.fits, s.spill <= 1) shouldBe ((0, 0, false, false, true, true))
              }
            }
            all.values.filter(_.max).foreach(s => withClue(s"at ${s.n} lines: ")(s.qtbar shouldBe false))
            over.foreach { s =>
              withClue(s"at ${s.n} lines: ") {
                s.h shouldBe most
                s.caret shouldBe true
                // (typed at its end: scrolled to its last line)
                if (!name.endsWith("Draft")) s.scrolled should be > 0
              }
            }
          }
      }
    }
  }
}
