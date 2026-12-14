package everyui.memory

import everyui.i18n.{Direction, Strings}
import everyui.theme.Theme
import reactify.Reactive

/** The reactions held by the values that live as long as the page does and that views bind to: the theme's (its
  * palette, its tokens, its fonts) and the language's. A view bound to one (`color := Theme.text()`) holds a reaction
  * on it until it is disposed of, so a view made and dropped undisposed shows here as a reaction that never goes, and
  * through it everything the view held stays: a person's own message kept its whole MessageView so, by a name never
  * shown. What a check counts before a case and after the case is taken apart. */
object ThemeReactions {
  /** The values, by name. */
  val held: List[(String, Reactive[?])] = List(
    "Theme.palette" -> Theme.palette,
    "Theme.family" -> Theme.family,
    "Theme.backgroundImage" -> Theme.backgroundImage,
    "Theme.surfaceOpacity" -> Theme.surfaceOpacity,
    "Theme.shape" -> Theme.shape,
    "Theme.density" -> Theme.density,
    "Theme.typeScale" -> Theme.typeScale,
    "Theme.elevation" -> Theme.elevation,
    "Theme.focusLook" -> Theme.focusLook,
    "Theme.lighting" -> Theme.lighting,
    "Theme.monoFamily" -> Theme.monoFamily,
    "Theme.dim" -> Theme.dim,
    "Theme.bubbleOpacity" -> Theme.bubbleOpacity,
    "Theme.codeOpacity" -> Theme.codeOpacity,
    "Theme.colorScheme" -> Theme.colorScheme,
    "Direction.rtl" -> Direction.rtl,
    "Strings.language" -> Strings.language)

  /** How many reactions each holds now, by name. */
  def each(): List[(String, Int)] = held.map(h => h._1 -> h._2.reactions().size)

  /** How many reactions they hold now, all told. */
  def count(): Int = held.foldLeft(0)((n, h) => n + h._2.reactions().size)
}
