package everyui.render

import everyui.access.Spoken
import everyui.component.types.SemanticRange

/** What a node is to VoiceOver on tvOS (its view's label, traits, value and hint), kept once something of it is said
  * (`RenderNode.setSemantics` and its kin): a node nothing says anything of keeps none. */
class ReaderState {
  var role: String = ""
  var level: Int = 0
  var label: String = ""
  /** A picture's words for what it shows (`setAlt`): its name, where it has no other. */
  var alt: String = ""
  /** The lit completion last read out of a field's list (`setCompletionList`). */
  var completion: String = ""
  var checked: Option[Boolean] = None
  var expanded: Option[Boolean] = None
  var selected: Option[Boolean] = None
  var range: Option[SemanticRange] = None
  var description: String = ""
  var disabled: Boolean = false
  var invalid: Boolean = false
  /** Its name as the focus last landed on it (`Access.nameOf`), where it was given none. */
  var name: String = ""
  /** What labels it on the screen (`setLabelledBy`). */
  var labeller: Option[RenderNode] = None

  /** Whether it is a group of others by its role (a dialog, a list), each of which VoiceOver reads on its own. */
  def group(): Boolean = ReaderState.groups.contains(role)

  /** Whether it is an element of its own to VoiceOver: it has a name or a role, and is no group of others, which as an
    * element would hide them all (a dialog named by its title, its buttons). */
  def element(): Boolean = !group() && (label.nonEmpty || role.nonEmpty || alt.nonEmpty)

  /** What it is called: the name it was given, else a picture's own words. */
  def named(): String = if (label.nonEmpty) label else alt

  /** UIKit's traits for it, by name ("button", "header", "selected"), a space between. */
  def traits(): String = {
    val kind = role match {
      case "button" | "menuitem" | "menuitemcheckbox" | "menuitemradio" | "tab" | "checkbox" | "switch" | "radio" |
           "option" | "combobox" => "button"
      case "link" => "link"
      case "heading" => "header"
      case "img" => "image"
      case "slider" => "adjustable"
      case "searchbox" => "searchField"
      case _ => if (alt.nonEmpty && role.isEmpty) "image" else ""
    }
    List(kind, if (selected.getOrElse(false)) "selected" else "", if (disabled) "notEnabled" else "")
      .filter(_.nonEmpty).mkString(" ")
  }

  /** Its value, in words: checked or not, expanded or not, its number, a heading's level, and wrong. */
  def value(): String = {
    val rank = if (role == "heading" && level > 0) everyui.i18n.Words("level").replace("{n}", level.toString) else ""
    (Spoken.stateOf(role, checked, expanded, None, range) ++
      List(rank, if (invalid) everyui.i18n.Words("invalidEntry") else "")).filter(_.nonEmpty).mkString(", ")
  }
}

object ReaderState {
  /** Roles that group others, each of which VoiceOver reads on its own. */
  val groups: List[String] = List("list", "listbox", "tree", "treegrid", "grid", "table", "menu", "menubar", "tablist",
    "radiogroup", "toolbar", "region", "navigation", "main", "dialog", "alertdialog", "log", "row", "rowgroup",
    "group", "article", "banner", "contentinfo", "presentation", "none")
}
