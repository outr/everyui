package everyui.terminal

/** A secondary click in a terminal (`Terminal.onSecondary`): a right-click, or a finger held. Where, in the terminal's
  * own coordinates, whether a finger held it, and the text selected in it then, if any: what an app's own menu needs.
  * It is also what the terminal's context menu's entries are made for (`Terminal.menuActions`). */
case class TerminalSecondary(terminal: Terminal, x: Double, y: Double, finger: Boolean, selection: Option[String])
