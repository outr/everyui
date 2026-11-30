package everyui.app

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.component.types.FontWeight
import everyui.render.Platform
import everyui.ui
import reactify.*

/** Counts in small round pills, as an app's unread badges draw them, to compare across backends: a row a font size (9 to
  * 12, semibold), in the system's face and then in Open Sans, and a column a pill's height (14 to 20), each holding "3"
  * and then "12", its words centred in it as an app centres them (`(pill - words) / 2`). Black words on a blue pill on
  * white, so a shot's dark pixels inside each pill are its digits' ink (`centre` says where each pill is). `zoom=1.25`
  * draws it all that much larger (`UiScale`). Logs each pill's words' measured size:
  *
  *   [ui] pills <family> <font> <pill> <words>: <width> x <height>
  */
object PillsDemo {
  val fonts: List[Double] = List(9.0, 10.0, 11.0, 12.0)
  val pills: List[Double] = List(14.0, 15.0, 16.0, 17.0, 18.0, 19.0, 20.0)
  val counts: List[String] = List("3", "12")
  val families: List[String] = List("", "Open Sans")
  /** The cell each pill is centred in, and where the grid starts. */
  val cell: Double = 40.0
  val left: Double = 20.0
  val top: Double = 20.0

  /** The centre of the pill of `family` (its index), `font` (its index), `pill` (its index) and `count` (its index). */
  def centre(family: Int, font: Int, pill: Int, count: Int): (Double, Double) =
    (left + (pill * counts.size + count) * cell + cell / 2.0, top + (family * fonts.size + font) * cell + cell / 2.0)

  /** A pill `size` tall holding `words` at `font` px in `family`, centred in it: the pill and its words. */
  def pill(words: String, size: Double, font: Double, family: String): (Container, TextView) = {
    val label = TextView(words, font, Color.Black)
    label.font.weight @= FontWeight.SemiBold
    if (family.nonEmpty) label.font.family @= family
    val dot = new Container
    dot.size.height @= size
    dot.size.width := math.max(size, label.size.width() + 8.0)
    dot.radius @= size / 2.0
    dot.backgroundColor @= Color.fromHex("#1e88e5")
    dot.children += label
    label.position.left := (dot.size.width() - label.size.width()) / 2.0
    label.position.top := (size - label.size.height()) / 2.0
    (dot, label)
  }

  def run(): Unit = {
    Platform.launchArg("zoom").toDoubleOption.foreach(z => everyui.theme.UiScale.factor @= z)
    val page = new Container
    page.size.width @= left * 2 + cell * pills.size * counts.size
    page.size.height @= top * 2 + cell * fonts.size * families.size
    page.backgroundColor @= Color.White
    val made = for {
      (family, fi) <- families.zipWithIndex
      (font, ni) <- fonts.zipWithIndex
      (size, pi) <- pills.zipWithIndex
      (words, ci) <- counts.zipWithIndex
    } yield {
      val (dot, label) = pill(words, size, font, family)
      val (cx, cy) = centre(fi, ni, pi, ci)
      dot.position.left := cx - dot.size.width() / 2.0
      dot.position.top @= cy - size / 2.0
      page.children += dot
      (family, font, size, words, label)
    }
    ui.backgroundColor @= Color.White
    ui.children += page
    Platform.after(1.0, () => made.foreach { (family, font, size, words, label) =>
      Platform.log("pills " + (if (family.isEmpty) "system" else family.replace(" ", "")) + " " + font + " " + size + " " +
        words + ": " + label.size.width() + " x " + label.size.height())
    })
  }
}
