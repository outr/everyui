package everyui.terminal

import everyui.i18n.Words

/** The words of a terminal's context menu, in the app's language (`everyui.i18n.Words`, "terminal." keys). */
object TerminalWords {
  def copy: String = Words("terminal.copy")
  def paste: String = Words("terminal.paste")
  def selectAll: String = Words("terminal.selectAll")
  def clear: String = Words("terminal.clear")
}
