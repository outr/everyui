package everyui.monaco.gallery

import everyui.monaco.{MonacoController, MonacoEditor, MonacoKeyCode, MonacoKeyMod}
import everyui.render.Platform
import everyui.ui

/** The gallery's Qt launcher with `--check=input`: one editor filling the window, two hundred lines in it so it
  * scrolls, and what reaches it logged for a check driving the window (QtMonacoInputSpec): `monaco ready` once its
  * editor is made, `monaco value <length>` as its words change, `monaco caret <line> <column>` as its caret moves and
  * `monaco scroll <top>` as it scrolls, `monaco alt-left` as the editor runs a command of its own on Alt+Left (so it
  * wants that key, which steps back through the app's paths elsewhere), and `monaco path <path>` as a step back or
  * forward through its paths arrives (one pushed as it starts, so there is one to go back to); and `monaco first <ms>`,
  * how long the editor took from the program's start to its first text (QtFirstTextSpec). */
object MonacoInputCheck {
  def run(): Unit = {
    val text = (1 to 200).map(i => "line " + i.toString).mkString("\n")
    val controller = MonacoController(initialValue = text, language = "plaintext")
    val editor = new MonacoEditor(controller)
    editor.size.width := ui.size.width()
    editor.size.height := ui.size.height()
    controller.attached.attach(on => if (on) {
      Platform.log("monaco ready")
      // how long from the program's start its first text took: the editor made, then a frame to draw it
      Platform.after(0.0, () => {
        Platform.log("monaco first " + ((System.nanoTime() - GalleryQt.started) / 1000000L).toString)
        Platform.log("monaco served " + everyui.render.QtWebGuests.served)
      })
    })
    controller.onDidChangeContent.attach(v => Platform.log("monaco value " + v.length.toString))
    controller.onDidChangeCursorPosition.attach(p => Platform.log("monaco caret " + p.line.toString + " " + p.column.toString))
    controller.onDidScroll.attach(s => Platform.log("monaco scroll " + s.scrollTop.toInt.toString))
    controller.addCommand(MonacoKeyMod.Alt | MonacoKeyCode.LeftArrow)(Platform.log("monaco alt-left"))
    Platform.onPath(p => Platform.log("monaco path " + p))
    Platform.pushPath("/monaco/input")
    ui.children += editor
  }
}
