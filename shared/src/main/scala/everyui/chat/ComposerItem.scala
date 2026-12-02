package everyui.chat

import everyui.font.MaterialIcon
import everyui.seam.Action

/** One of the app's entries in a [[Composer]]'s "+" menu (`Composer.plusItems`), after its own (Upload files, Mention
  * someone): its words, a glyph before them where it has one, a line of detail under them, and what choosing it does.
  * `ComposerItem.separator` is a rule between groups. It is one of `Composer.addActions`' (`toAction`). */
case class ComposerItem(label: String, icon: Option[MaterialIcon] = None, detail: String = "",
                        action: () => Unit = () => (), separator: Boolean = false) {
  /** It as an `Action`, named by its words; a rule as `ComposerItem.rule`. */
  def toAction: Action =
    if (separator) Action(ComposerItem.rule, "", _ => ())
    else Action(label, label, finished => {
      action()
      finished(true)
    }, icon.getOrElse(MaterialIcon.Empty), detail = detail)
}

object ComposerItem {
  /** A rule between groups of entries. */
  val separator: ComposerItem = ComposerItem("", separator = true)
  /** The id of a rule among a "+" menu's actions (`Composer.addActions`). */
  val rule: String = "composer.rule"

  /** `a` as an entry of the "+" menu. */
  def from(a: Action): ComposerItem =
    if (a.id == rule) separator
    else ComposerItem(a.label, if (a.icon == MaterialIcon.Empty) None else Some(a.icon), a.detail, () => a.perform())
}
