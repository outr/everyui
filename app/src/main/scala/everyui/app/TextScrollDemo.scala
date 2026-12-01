package everyui.app

import everyui.component.types.ScrollChain
import everyui.component.{Column, ScrollContainer, TextView}
import everyui.render.Platform
import everyui.text.TextArea
import everyui.theme.Theme
import everyui.ui

/** Boxes of lines in a page that scrolls (Matt's ruling of 2026-11-30): the wheel, a touchpad, a finger's drag and the
  * page keys over a box whose words overflow scroll its words first, and only once they are at their end the page
  * (`TextArea.scrollChain`); a box whose words all show passes them straight to the page. Down the page: a note of
  * sixty lines, a box of two, a read-only log and code whose lines run past its edge, and room under them to scroll to.
  * `contain=1` keeps every scroll in a box whose words overflow (`ScrollChain.Contain`, for every box). Logs where the
  * page and each box have scrolled to, and which box is being edited, as they change, for a check to follow:
  *
  *   [ui] textscroll page=0 note=120 short=0 log=0 code=0,0 editing=none
  *   [ui] textscroll ok
  */
object TextScrollDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    if (Platform.launchArg("contain") == "1") TextArea.defaults.scrollChain @= ScrollChain.Contain
    val width = math.min(420.0, ui.size.width() - 32.0)
    val note = area(width, (1 to 60).map(i => "Line " + i + " of the note").mkString("\n"))
    note.label @= "Note"
    val short = area(width, "Two lines\nall of which show")
    short.label @= "Short"
    val log = area(width, (1 to 40).map(i => "12:00:" + (if (i < 10) "0" else "") + i + " step " + i + " done")
      .mkString("\n"))
    log.label @= "Log"
    log.readOnly @= true
    val code = area(width, (1 to 40).map(i => "val line" + i + " = \"" + ("x" * 90) + "\"").mkString("\n"))
    code.label @= "Code"
    code.code @= true
    val room = new TextView {
      content @= "Room to scroll the page into."
      color := Theme.muted()
      size.height @= 1200.0
    }
    val body = Column(16.0)(heading("A note"), note, heading("All showing"), short, heading("A read-only log"), log,
      heading("Code"), code, room)
    body.position.left @= 16.0
    body.position.top @= 16.0
    val page = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    page.content.children += body
    ui.children += page
    var said = ""
    def tell(): Unit = {
      def at(a: TextArea, across: Boolean = false): Long = math.round(a.field.map(_.scrolled(across)).getOrElse(0.0))
      val now = "textscroll page=" + math.round(page.offset()) + " note=" + at(note) + " short=" + at(short) + " log=" +
        at(log) + " code=" + at(code, true) + "," + at(code) + " editing=" +
        List(note, short, log, code).find(_.editing()).map(_.label()).getOrElse("none")
      if (now != said) {
        said = now
        Platform.log(now)
      }
      Platform.after(0.1, () => tell())
    }
    Platform.after(0.5, () => {
      Platform.log("textscroll ok")
      tell()
      if (Platform.freezeSeconds() >= 0.0) Platform.frozen()
    })
  }

  private def area(width: Double, words: String): TextArea = {
    val a = new TextArea(width = width, minHeight = 160.0)
    a.value @= words
    a
  }

  private def heading(words: String): TextView = new TextView {
    content @= words
    font.size @= 18.0
    color := Theme.text()
  }
}
