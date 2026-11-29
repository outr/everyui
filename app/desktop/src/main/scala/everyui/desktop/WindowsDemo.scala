package everyui.desktop

import everyui.Color
import everyui.component.*
import everyui.layout.VerticalLayout
import everyui.menu.MenuItem
import everyui.render.Platform
import everyui.theme.Theme
import everyui.tray.{Tray, TrayImage}
import everyui.ui
import everyui.window.Windows
import reactify.*

/** The app's windows on the desktop (`--demo=windows`): each says its path, its process and whether it is the
  * primary, in a colour of its path's own; New window (a button, and the tray's menu, which only the primary shows)
  * opens another at `/w/<n>`. Each window logs itself as it starts and as it becomes the primary
  * ("[ui] [windows] pid 4242 at /w/1, primary false"), for a check to read. */
object WindowsDemo {
  private val shades = List("#e3f2fd", "#fff3e0", "#e8f5e9", "#f3e5f5", "#fffde7", "#e0f7fa")

  def run(): Unit = {
    val pid = new java.io.File("/proc/self").getCanonicalFile.getName
    val path = Platform.path()
    val opened = Var(0)
    def open(): Unit = {
      opened @= opened() + 1
      val at = "/w/" + pid + "-" + opened()
      Platform.log("[windows] pid " + pid + " opens " + at + ": " + Platform.openWindow(at))
    }
    def said(): Unit = Platform.log("[windows] pid " + pid + " at " + (if (path.isEmpty) "/" else path) +
      ", primary " + Windows.primary())
    said()
    Windows.primary.attach(_ => said())

    val ground = new Container {
      size.width := ui.size.width()
      size.height := ui.size.height()
      backgroundColor @= Color.fromHex(shades(math.abs(path.hashCode) % shades.size))
    }
    val card = new Container {
      position.left @= 48.0
      position.top @= 48.0
      size.width @= 520.0
      padding @= 24.0
      radius @= 12.0
      backgroundColor := Theme.surface()
      layout @= Some(VerticalLayout(12.0))
      children ++= List(
        TextView("Window at " + (if (path.isEmpty) "/" else path), 28.0),
        TextView("Process " + pid, 16.0, Theme.muted()),
        TextView.bound(if (Windows.primary()) "The primary window" else "Not the primary", 16.0),
        new Button("New window", () => open()))
    }
    ui.children ++= List(ground, card)

    if (Tray.supported) Tray.show(TrayImage.disc(Theme.accent(), 64), "Windows demo").foreach { t =>
      t.menu := List(MenuItem("New window", () => open()), MenuItem.separator, MenuItem("Quit", () => sys.exit(0)))
    }
  }
}
