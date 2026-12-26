package everyui.app

import everyui.Color
import everyui.component.{Container, Row, TextView}
import everyui.focus.Focus
import everyui.render.Platform
import everyui.ui
import reactify.*

/** The input model: three focusable boxes in a row. An arrow moves the focus (the focused box is blue), Enter or a click
  * reports a click, the pointer's entering and leaving are logged. With `probe=1` the demo drives the shared focus
  * layer itself and prints one line to compare across platforms:
  *
  *   [ui] input ok focus=a focus=b click=b focus=a
  *
  * With `edit=1` a click on the last box asks the platform's keyboard for words (`Platform.editText`), over the app: once
  * it is gone, the arrows are the app's again (tvos/macCheck presses them with an Apple TV's remote).
  */
object InputDemo {
  private var log: List[String] = Nil

  def run(): Unit = {
    val boxes = List("a", "b", "c").map(name => box(name))
    // in a row, whose layout says where Left and Right go (nothing is found by where it is on the screen)
    val row = Row(40.0)(boxes*)
    row.position.left @= 100.0
    row.position.top @= 100.0
    ui.children += row
    boxes.head.focus()
    if (Platform.launchArg("edit") == "1") boxes.last.event.click.attach(_ =>
      Platform.editText("Words", "", secure = false, words => Platform.log("edited " + words.length.toString)))
    if (Platform.launchArg("probe") == "1") {
      List("ArrowRight", "Enter", "ArrowLeft", "ArrowDown").foreach { key =>
        Focus.key(key, true)
        Focus.key(key, false)
      }
      Platform.log("input ok " + log.reverse.mkString(" "))
    }
  }

  private def note(entry: String): Unit = {
    log = entry :: log
    Platform.log(entry)
  }

  private def box(name: String): Container = new Container {
    size.width @= 180.0
    size.height @= 120.0
    radius @= 12.0
    focusable @= true
    backgroundColor := (if (focused()) Color.fromHex("1565c0") else Color.fromHex("616161"))
    children += new TextView {
      content @= name
      font.size @= 40.0
      color @= Color.White
      position.left @= 20.0
      position.top @= 20.0
    }
    focused.attach(f => if (f) note("focus=" + name))
    event.click.attach(_ => note("click=" + name))
    event.pointer.enter.attach(_ => Platform.log("enter " + name))
    event.pointer.leave.attach(_ => Platform.log("leave " + name))
  }
}
