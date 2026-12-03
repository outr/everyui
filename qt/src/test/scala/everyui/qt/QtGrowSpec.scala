package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A box of lines that grows with its lines (a Composer's, a growing TextArea) shows every line until it is at its
  * most, and past it scrolls with the caret's line in view: Voidcraft on 0.1.79 (Qt, the JVM edition) saw Shift+Enter in
  * the Composer grow the box only part way, and then its words scroll inside it, the first line out of view and a bar
  * beside them (fixed on master before this; this holds it). The example's `--demo=grow` (GrowDemo: a Composer and a
  * growing TextArea typed into, and a Composer and a growing TextArea given a draft one line longer at a time) as a
  * program on an X display of the spec's own (QtOnDisplay), under each renderer, at 1 and 1.5 of the screen's pixels to
  * the window's, its walk typing the lines (Shift+Enter in the Composer, Enter in the TextArea) as the keyboard sends
  * them. Each box at each line count: under its most, every line shows (nothing for Qt to scroll, its words scrolled 0,
  * no bar of Qt's or thin one) and it reaches its most within the lines given; at its most with more lines than show,
  * the caret's line in view, Qt's own bar never shown, and the typed boxes scrolled to their last line. */
class QtGrowSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private val lines = GrowDemo.lines

  // the lines typed into the box at the window's point `x`, `y`: the first, then each after a new line made by `enter`
  private def typed(x: Double, y: Double, enter: String): List[String] =
    List("wclick:" + x + ":" + y, "wait:0.3", "typein:line 1", "wait:0.4") ++
      (2 to lines).toList.flatMap(i => List(enter, "typein:line " + i, "wait:0.4"))

  private val walk: String = (List("until:grow up:60", "activate", "wait:0.5", "until:grow restored:60",
    "log:composer") ++ typed(200.0, 40.0, "wkey:Enter:8") ++
    List("log:area") ++ typed(200.0, 360.0, "wkey:Enter") ++
    List("wait:1.0", "log:end", "quit")).mkString(";")

  /** A box's state as the demo logged it. */
  private case class State(n: Int, h: Int, max: Boolean, range: Int, scrolled: Int, qtbar: Boolean, thin: Boolean,
                           fits: Boolean, caret: Boolean)

  for (renderer <- QtOnDisplay.renderers; scale <- Seq("1", "1.5")) {
    s"A box of lines that grows, under the $renderer renderer at $scale" should {
      lazy val ran = {
        val dir = new File(s"target/everyui-qt-grow-spec/$renderer-$scale").getAbsoluteFile
        QtOnDisplay.run(SpecApps.example, Seq("--demo=grow", "--size=1240x700"), walk, scale, dir, renderer = renderer)
      }
      // each line count's last state, for the box `name`
      def states(name: String): Map[Int, State] = ran.lines.filter(_.contains("grow " + name + " n ")).map { l =>
        val w = l.substring(l.indexOf("grow " + name + " n ") + ("grow " + name + " ").length).trim.split(' ')
        def at(key: String): Int = w(w.indexOf(key) + 1).toInt
        State(at("n"), at("h"), at("max") == 1, at("range"), at("scrolled"), at("qtbar") == 1, at("thin") == 1,
          at("fits") == 1, at("caret") == 1)
      }.groupBy(_.n).view.mapValues(_.last).toMap
      def clue: String = ran.lines.filter(l => l.contains("[walk]") || l.contains("grow ")).mkString("\n")

      for (name <- List("composer", "area", "composerDraft", "areaDraft")) {
        s"show every line of the $name until it is at its most, and keep its caret's line in view past it" in
          withClue(clue) {
            ran.code shouldBe 0
            val all = states(name)
            all.keySet shouldBe (1 to lines).toSet
            val under = all.values.filterNot(_.max).toList
            val over = all.values.filter(s => s.max && !s.fits).toList
            // lines enough to come just under its most, and then past it
            under.map(_.n).max should be >= 5
            over should not be empty
            under.foreach { s =>
              withClue(s"at ${s.n} lines: ") {
                (s.range, s.scrolled, s.qtbar, s.thin, s.fits) shouldBe ((0, 0, false, false, true))
              }
            }
            all.values.filter(_.max).foreach(s => withClue(s"at ${s.n} lines: ")(s.qtbar shouldBe false))
            over.foreach { s =>
              withClue(s"at ${s.n} lines: ") {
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
