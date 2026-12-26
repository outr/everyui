package everyui.app

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.ui

/** A message with a menu (`demo=holdmenu`) and things to press in it: a finger held on the link, which has no menu of
  * its own, opens the message's, and a tap on it is its click; held on the chip, the chip's own opens. The second
  * message's menu is empty, so a link held there clicks as it lifts. Logged as `hold: …`. */
object HoldMenuDemo {
  def run(): Unit = {
    ui.backgroundColor @= Color.White
    message(80.0, "message", menu = true)
    message(320.0, "bare", menu = false)
  }

  private def message(top: Double, name: String, menu: Boolean): Unit = {
    val message = box(20.0, top, 340.0, 200.0, Color.LightGray, name)
    message.event.pointer.menu.attach { e =>
      Platform.log("hold: " + name + " asked")
      if (menu) Menu.at(e.x, e.y, List(MenuItem("Of the " + name, () => Platform.log("hold: chosen"))))
    }
    val link = box(20.0, 50.0, 300.0, 50.0, Color.SkyBlue, name + " link")
    link.event.click.attach(_ => Platform.log("hold: " + name + " link clicked"))
    val chip = box(20.0, 120.0, 300.0, 50.0, Color.Orange, name + " chip")
    chip.event.click.attach(_ => Platform.log("hold: " + name + " chip clicked"))
    Menu.context(chip)(List(MenuItem("Of the chip", () => ())))
    message.children += link
    message.children += chip
    ui.children += message
  }

  private def box(left: Double, top: Double, width: Double, height: Double, color: Color, words: String): Container = {
    val box = new Container
    box.position.left @= left
    box.position.top @= top
    box.size.width @= width
    box.size.height @= height
    box.backgroundColor @= color
    val label = new TextView
    label.content @= words
    box.children += label
    box
  }
}
