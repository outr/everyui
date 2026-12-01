package everyui.monaco.gallery

import everyui.monaco.{MonacoController, MonacoEditor}
import everyui.render.Platform
import everyui.ui

/** The gallery's Qt launcher with `--check=input`: one editor filling the window, two hundred lines in it so it
  * scrolls, and what reaches it logged for a check driving the window (QtMonacoInputSpec): `monaco ready` once its
  * editor is made, `monaco value <length>` as its words change, `monaco caret <line> <column>` as its caret moves and
  * `monaco scroll <top>` as it scrolls. */
object MonacoInputCheck {
  def run(): Unit = {
    val text = (1 to 200).map(i => "line " + i.toString).mkString("\n")
    val controller = MonacoController(initialValue = text, language = "plaintext")
    val editor = new MonacoEditor(controller)
    editor.size.width := ui.size.width()
    editor.size.height := ui.size.height()
    controller.attached.attach(on => if (on) Platform.log("monaco ready"))
    controller.onDidChangeContent.attach(v => Platform.log("monaco value " + v.length.toString))
    controller.onDidChangeCursorPosition.attach(p => Platform.log("monaco caret " + p.line.toString + " " + p.column.toString))
    controller.onDidScroll.attach(s => Platform.log("monaco scroll " + s.scrollTop.toInt.toString))
    ui.children += editor
  }
}
