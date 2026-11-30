package everyui.font

/** A bundled face (`assets/fonts/`): the file every backend loads, and the vertical metrics every backend lays a line
  * of text out with.
  *
  * Each platform's own idea of a line's height differs — a browser's `line-height: normal`, a SceneGraph `Label`'s
  * bounding rect, an Android `TextView`, a JavaFX `Text` — so no backend asks its platform. They all take the box
  * from here, and the geometry is identical everywhere. The numbers are the fonts' own (`unitsPerEm`, and the
  * ascender and descender a browser uses); `tools/check.sh` fails if they drift from the files.
  *
  * An `italic` face is the family's slanted one, drawn for text marked italic (a styled run) where a platform can;
  * a family is never answered with it otherwise. */
class Face(val family: String, val weight: Int, val file: String, val unitsPerEm: Double, val ascender: Double,
           val descender: Double, val italic: Boolean = false) {
  /** The height of one line at `size` pixels: ascent plus descent, rounded to whole pixels. */
  def lineHeight(size: Double): Double = ((ascender + descender) * size / unitsPerEm + 0.5).toInt.toDouble

  /** From the top of that line box to the baseline, with the rounding's leftover split evenly above and below. */
  def baseline(size: Double): Double = (lineHeight(size) + (ascender - descender) * size / unitsPerEm) / 2.0

  /** Where a browser puts the baseline in that line box, as Chrome lays a line out (font_metrics.cc): in the screen's
    * pixels, `ratio` of them to the app's pixel, the face's ascent and descent each rounded to whole ones, a `system`
    * face's descent rounded down taking a pixel from its ascent on a screen of more than one pixel to the pixel (where
    * Chrome places its letters at fractions of one), and the line's leading split about them with the part above
    * rounded down; in the app's pixels. `baseline` is the same line unrounded, up to a pixel and a quarter off the web.
    * Qt's layer has the same rule in its C++ (`webBaseline`, from the line's own ascent and descent). */
  def webBaseline(size: Double, ratio: Double, system: Boolean = false): Double =
    Face.webBaseline(ascender * size / unitsPerEm, descender * size / unitsPerEm, lineHeight(size), ratio, system)
}

object Face {
  /** A browser's baseline in a line `lineHeight` tall of words `ascent` above it and `descent` below (the app's
    * pixels), on a screen of `ratio` pixels to the app's: the rule of a face's `webBaseline`, for any metrics. */
  def webBaseline(ascent: Double, descent: Double, lineHeight: Double, ratio: Double, system: Boolean): Double = {
    val d = if (ratio > 0.0) ratio else 1.0
    var above = math.round(ascent * d).toDouble
    var below = math.round(descent * d).toDouble
    if (system && d > 1.0 && below < descent * d && above >= 1.0) {
      above -= 1.0
      below += 1.0
    }
    (above + math.floor((lineHeight * d - above - below) / 2.0)) / d
  }
}
