package everyui.render

import everyui.font.FontMatch
import javafx.scene.text.{Font, FontPosture, FontWeight}

import scala.collection.mutable

/** A weight in an installed family, the system's among them. JavaFX's `Font.font` weighs a family as bold or not, so a
  * semibold 600 asked of it came back regular: `Font.font("System", FontWeight.SEMI_BOLD, size)` is System Regular. A
  * weight is drawn here in the family's face a browser chooses for it (`FontMatch`, CSS's font matching: above 500 the
  * lightest at or above it, then the heaviest below; 400 to 500 up to 500, then lighter, then heavier; below 400 the
  * heaviest at or below it, then lighter), found by its name (JavaFX lists a semibold face apart, as "Noto Sans
  * SemiBold" beside "Noto Sans", or within the family, as "System Bold"), and in its bold where a weight of 600 or
  * more has no face that heavy, as a browser makes one bold. A face of another width ("Condensed") is no choice. A
  * bundled face (Faces) is chosen by weight in shared code and loaded by Host.font, not here.
  *
  * {{{
  *   FontWeights("System", 600, italic = false, 16.0)   // System Bold where the system family has no semibold
  * }}} */
object FontWeights {
  // the words a face's name gives its weight by, each before any it contains ("semibold" before "bold")
  private val named: List[(String, Int)] = List("hairline" -> 100, "thin" -> 100, "extralight" -> 200,
    "ultralight" -> 200, "light" -> 300, "medium" -> 500, "semibold" -> 600, "demibold" -> 600, "extrabold" -> 800,
    "ultrabold" -> 800, "bold" -> 700, "black" -> 900, "heavy" -> 900)
  // the words a face's name gives another width by
  private val widths: List[String] = List("condensed", "expanded", "narrow", "compressed", "extended")

  // a family's faces, looked up once (on the FX thread)
  private val faces = mutable.Map.empty[String, List[(String, Int, Boolean)]]

  /** `family` at CSS `weight`, upright or `italic`, at `size`: in the face a browser chooses of those as slanted as
    * asked, regular where that is 400, and bold where a weight of 600 or more has none of 600 or more. */
  def apply(family: String, weight: Int, italic: Boolean, size: Double): Font = {
    val posture = if (italic) FontPosture.ITALIC else FontPosture.REGULAR
    val slanted = of(family).filter(_._3 == italic)
    val chosen = FontMatch.weight(slanted.map(_._2), weight)
    slanted.find(_._2 == chosen) match {
      case Some((name, w, _)) if w != 400 && (weight < 600 || w >= 600) => new Font(name, size)
      case _ => Font.font(family, if (weight >= 600) FontWeight.BOLD else FontWeight.NORMAL, posture, size)
    }
  }
  /** Looks the families up afresh: a font file was loaded, which may have added a face to one. */
  def forget(): Unit = faces.clear()

  /** The weight a face's style ("SemiBold Italic") gives it: 400 where it names none. */
  def weightOf(style: String): Int = {
    val letters = style.toLowerCase.filter(_.isLetter)
    named.find { case (word, _) => letters.contains(word) }.map(_._2).getOrElse(400)
  }

  // the faces of `family` and of the families named for one of its weights ("Noto Sans Medium"), of its own width:
  // name, weight, italic
  private def of(family: String): List[(String, Int, Boolean)] = faces.getOrElseUpdate(family, {
    val prefix = family + " "
    val families = Font.getFamilies.toArray.toList.map(_.toString).filter(f => f == family ||
      (f.startsWith(prefix) && f.drop(prefix.length).split(' ').forall(w => named.exists(_._1 == w.toLowerCase))))
    families.flatMap(f => Font.getFontNames(f).toArray.toList.map(_.toString)).distinct
      .map(name => (name, name.stripPrefix(family).toLowerCase)).collect {
        case (name, style) if !widths.exists(style.contains) =>
          (name, weightOf(style), style.contains("italic") || style.contains("oblique"))
      }
  })
}
