package everyui.desktop

import everyui.{Color, Window}
import everyui.component.*
import everyui.layout.VerticalLayout
import everyui.menu.MenuItem
import everyui.render.Platform
import everyui.theme.Theme
import everyui.tray.{Tray, TrayImage}
import everyui.window.Windows
import reactify.*

/** The app's windows on the desktop (`--demo=windows`), every one in the one process: each says its path, its window and
  * the process, in a colour of its path's own; New window (a button, and the tray's menu, which the primary shows)
  * opens another at `/w/<pid>-<n>`. Each window logs itself as it starts and as its process becomes the primary
  * ("[ui] [windows] pid 4242 window 2 at /w/4242-1, primary true"), and as it closes ("[ui] [windows] pid 4242 window 2
  * closed"), for a check to read. `setup` is the app's once (its tray), `run` each window's. A window at `/fail/…`
  * throws as its content is made, and one at `/slow/<s>/…` takes `s` seconds to make it (the app's thread held, as a
  * heavy window holds it); a failed one is logged ("[windows] pid 4242 window 3 run failed: …") and shows what EveryUI
  * shows (`Window.showRunFailed`), or is closed with `--onfail=close`. */
object WindowsDemo {
  private val shades = List("#e3f2fd", "#fff3e0", "#e8f5e9", "#f3e5f5", "#fffde7", "#e0f7fa")
  private lazy val pid = new java.io.File("/proc/self").getCanonicalFile.getName
  private val opened = Var(0)

  private def open(): Unit = {
    opened @= opened() + 1
    val at = "/w/" + pid + "-" + opened()
    Platform.log("[windows] pid " + pid + " opens " + at + ": " + Platform.openWindow(at))
  }

  /** The app's own, once: its tray, whose New window opens another; and with `--auto=`, steps taken a little apart,
    * each logged, for a check to drive the app by (`open:/path` a window opened at a path in the window acting,
    * `close:<n>` window n closed as its close button closes it, `keep` the app kept going with every window closed, `say` each window's geometry logged). */
  def setup(): Unit = {
    if (Tray.supported) Tray.show(TrayImage.disc(Theme.accent(), 64), "Windows demo").foreach { t =>
      t.menu := List(MenuItem("New window", () => open()), MenuItem.separator, MenuItem("Quit", () => sys.exit(0)))
    }
    Window.onRunFailed { (w, t) =>
      Platform.log("[windows] pid " + pid + " window " + w.number + " run failed: " + t.getMessage)
      if (Platform.launchArg("onfail") == "close") w.close() else Window.showRunFailed(w, t)
    }
    val steps = Platform.launchArg("auto").split(',').toList.filter(_.nonEmpty)
    def step(left: List[String]): Unit = left match {
      case s :: rest =>
        Platform.log("[windows] pid " + pid + " step " + s)
        if (s.startsWith("open:")) Platform.openWindow(s.drop(5))
        else if (s.startsWith("close:")) Window.all.find(_.number.toString == s.drop(6)).foreach(_.close())
        else if (s == "keep") Windows.keepRunning(true)
        else if (s == "say") Window.all.foreach(w => Platform.log("[windows] pid " + pid + " window " + w.number +
          " geometry " + w.geometry().fold("none")(g => g.x + "," + g.y + "," + g.width + "," + g.height + "," + g.maximized +
          "," + g.screen)))
        Platform.after(0.6, () => step(rest))
      case Nil => Platform.log("[windows] pid " + pid + " steps done, open " + Window.all.map(_.number).mkString(" "))
    }
    if (steps.nonEmpty) Platform.after(1.0, () => step(steps))
  }

  /** A window's content. */
  def run(): Unit = {
    val here = Window.current
    val root = here.root
    val path = Platform.path()
    val where = if (path.isEmpty) "/" else path
    def said(): Unit = Platform.log("[windows] pid " + pid + " window " + here.number + " at " + where +
      ", primary " + Windows.primary())
    said()
    Windows.primary.attach(_ => if (here.isOpen) said())
    here.onClose(() => Platform.log("[windows] pid " + pid + " window " + here.number + " closed"))
    if (where.startsWith("/fail/")) throw new IllegalStateException("the demo's window at " + where + " fails")
    if (where.startsWith("/slow/"))
      where.split('/').lift(2).flatMap(_.toDoubleOption).foreach(s => Thread.sleep((s * 1000.0).toLong))

    val ground = new Container {
      size.width := root.size.width()
      size.height := root.size.height()
      backgroundColor @= Color.fromHex(shades(math.abs(where.hashCode) % shades.size))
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
        TextView("Window at " + where, 28.0),
        TextView("Window " + here.number + " of process " + pid, 16.0, Theme.muted()),
        TextView.bound(if (Windows.primary()) "The primary" else "Not the primary", 16.0),
        new Button("New window", () => open()))
    }
    root.children ++= List(ground, card)
    Platform.log("[windows] pid " + pid + " window " + here.number + " made")
  }
}
