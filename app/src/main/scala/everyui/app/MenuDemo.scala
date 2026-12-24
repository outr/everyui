package everyui.app

import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui

/** A context menu with a submenu in it, and another in that (`demo=menu`), up at 60, 60 from the start and again a second
  * after it closes: an entry stays lit for as long as its submenu is open, by the mouse, a finger, the keys or a remote.
  * What is chosen is logged (`[ui] menu chose Archive`). */
object MenuDemo {
  def run(): Unit = {
    ui.backgroundColor := Theme.background()
    Platform.after(0.5, () => open())
  }

  private def open(): Unit = {
    Menu.at(60.0, 60.0, List(choose("Open"),
      MenuItem.sub("Transfer", List(choose("Upload"), choose("Download"),
        MenuItem.sub("To a device", List(choose("Phone"), choose("Laptop"))))),
      MenuItem.sub("Share", List(choose("Mail"), choose("Link"))), choose("Archive")), () => again())
    Platform.log("menu up")
  }

  private def choose(label: String): MenuItem = MenuItem(label, () => {
    Platform.log("menu chose " + label)
    again()
  })

  private def again(): Unit = Platform.after(1.0, () => open())
}
