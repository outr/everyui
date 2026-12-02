package everyui.access

import everyui.component.Component
import everyui.component.types.SemanticRange
import everyui.i18n.Words

/** What a screen reader is told of a component where the platform gives it no tree of its own to read: a Roku's Audio
  * Guide, which says only what the app tells it, hears the whole of it as the focus lands (`focus`), and tvOS's
  * VoiceOver, which reads a view's label, traits, value and hint, is given the parts it has no way to find
  * (`nameOf`, `describedOf`, `stateOf`). Read only while a reader is on: what it asks of a component (`labelledBy`,
  * `describedBy`, `disabled`, `invalid`) is made as it is asked. */
object Spoken {
  /** Its name (`Access.nameOf`), else the words of what labels it on the screen (`Component.labelledBy`). */
  def nameOf(c: Component): String = {
    val own = Access.nameOf(c)
    if (own.nonEmpty) own else c.labelledBy().map(l => Access.nameOf(l)).getOrElse("")
  }

  /** The words of what describes it on the screen (`Component.describedBy`), "" where nothing does. */
  def describerOf(c: Component): String = c.describedBy().map(d => Access.nameOf(d)).getOrElse("").trim

  /** Its description (`accessibleDescription`), then the words of what describes it on the screen (`describedBy`), as
    * the web reads `aria-describedby`; either alone where the other is empty or the same. */
  def describedOf(c: Component): String = {
    val own = c.describedNow.trim
    val shown = describerOf(c)
    if (shown.isEmpty || shown == own) own else if (own.isEmpty) shown else own + ". " + shown
  }

  /** What a role is, in words ("button", "heading"), with a heading's level ("heading, level 2"): "" for a role that
    * says nothing of its own (a plain box, the page's main part). */
  def whatOf(role: String, level: Int): String = {
    val word = role match {
      case "button" => Words("roleButton")
      case "link" => Words("roleLink")
      case "checkbox" | "menuitemcheckbox" => Words("roleCheckbox")
      case "switch" => Words("roleSwitch")
      case "radio" | "menuitemradio" => Words("roleRadio")
      case "tab" => Words("roleTab")
      case "heading" => Words("roleHeading")
      case "slider" => Words("roleSlider")
      case "textbox" | "searchbox" => Words("roleTextbox")
      case "combobox" => Words("roleCombobox")
      case "list" | "listbox" => Words("roleList")
      case "listitem" | "option" => Words("roleOption")
      case "img" => Words("roleImage")
      case "menu" | "menubar" => Words("roleMenu")
      case "menuitem" => Words("roleMenuitem")
      case "dialog" | "alertdialog" => Words("roleDialog")
      case "table" | "grid" | "treegrid" => Words("roleTable")
      case _ => ""
    }
    if (role == "heading" && level > 0) word + ", " + Words("level").replace("{n}", level.toString) else word
  }

  /** How it stands, in words: checked or not (a switch on or off), expanded or collapsed, selected, and its value. */
  def stateOf(role: String, checked: Option[Boolean], expanded: Option[Boolean], selected: Option[Boolean],
              range: Option[SemanticRange]): List[String] = {
    val switched = role == "switch"
    val check = checked match {
      case Some(true) => if (switched) Words("on") else Words("checked")
      case Some(false) => if (switched) Words("off") else Words("notChecked")
      case None => ""
    }
    val open = expanded match {
      case Some(true) => Words("expanded")
      case Some(false) => Words("collapsed")
      case None => ""
    }
    val chosen = if (selected.getOrElse(false)) Words("selected") else ""
    val value = range.map(r => if (r.text.nonEmpty) r.text else Spoken.number(r.now)).getOrElse("")
    List(check, open, chosen, value).filter(_.nonEmpty)
  }

  /** All of it, as the focus lands on it: its name, what it is, how it stands, out of use or wrong, then its
    * description ("Save, button. Saves your changes"). */
  def focus(c: Component): String = {
    val s = c.semantics()
    val role = Access.roleOf(c)
    val parts = List(nameOf(c), whatOf(role, s.level)) ++ stateOf(role, s.checked, s.expanded, s.selected, s.range) ++
      List(if (c.disabled()) Words.unavailable else "", if (c.invalid().nonEmpty) Words("invalidEntry") else "")
    val said = parts.filter(_.nonEmpty).mkString(", ")
    val wrong = c.invalid().trim
    val described = List(describedOf(c), wrong).filter(_.nonEmpty).mkString(". ")
    if (described.isEmpty) said else if (said.isEmpty) described else said + ". " + described
  }

  // a number as it is said: whole where it is whole
  private def number(d: Double): String = if (d == d.toLong.toDouble) d.toLong.toString else d.toString
}
