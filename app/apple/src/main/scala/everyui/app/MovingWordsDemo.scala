package everyui.app

import everyui.component.RichText
import everyui.render.Platform
import everyui.text.TextRun
import everyui.theme.Theme
import everyui.ui

/** Ten pictures that move among a paragraph's words (`TextRun.image`, a custom emoji's), each a square that is red, blue
  * and green by turns, a third of a second each: to sit in the line as a letter does, and the words round them to stay
  * still. With Reduce Motion on all are red. Logs `movingwords ok` once it is shown; whether they move is for the eye,
  * or two screenshots a third of a second apart. */
object MovingWordsDemo {
  private val square = "data:image/gif;base64,R0lGODlhCAAIAKEAAOU5NR6I5UOgRwAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQAHgAAACwAAAAACAAIAAACJQQIECBAgAABAgQIECBAgAABAgQIECBAgAABAgQIECBAgAABAgUAIfkEAB4AAAAsAAAAAAgACAAAAiVMmDBhwoQJEyZMmDBhwoQJEyZMmDBhwoQJEyZMmDBhwoQJEyYFACH5BAAeAAAALAAAAAAIAAgAAAIllChRokSJEiVKlChRokSJEiVKlChRokSJEiVKlChRokSJEiVKBQA7"

  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    val runs = (1 to 10).toList.flatMap(i =>
      List(TextRun(":square" + i.toString + ":", image = square), TextRun(" and on it goes, ")))
    val width = math.min(560.0, ui.size.width() - 32.0)
    val words = RichText(TextRun("Among words: ") :: runs ::: List(TextRun("each in its place.")), width, 20.0)
    words.position.left @= 16.0
    words.position.top @= 80.0
    ui.children += words
    Platform.log("movingwords ok")
  }
}
