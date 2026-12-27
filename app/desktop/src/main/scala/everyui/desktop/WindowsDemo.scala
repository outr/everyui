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
  * heavy window holds it), or at `/slow/gate/…` until `--gate=<file>` is there; a failed one is logged
  * ("[windows] pid 4242 window 3 run failed: …") and shows what EveryUI shows (`Window.showRunFailed`), or is closed
  * with `--onfail=close`. */
object WindowsDemo {
  private val shades = List("#e3f2fd", "#fff3e0", "#e8f5e9", "#f3e5f5", "#fffde7", "#e0f7fa")
  private lazy val pid = new java.io.File("/proc/self").getCanonicalFile.getName
  private val opened = Var(0)
  // the setting `remember` keeps the windows after the first in, for `--reopen=1`
  private val Session = "demo.windows.session"

  private def open(): Unit = {
    opened @= opened() + 1
    val at = "/w/" + pid + "-" + opened()
    Platform.log("[windows] pid " + pid + " opens " + at + ": " + Platform.openWindow(at))
  }

  /** The app's own, once: its tray, whose New window opens another; and with `--auto=`, steps taken a little apart,
    * each logged, for a check to drive the app by (`open:/path` a window opened at a path in the window acting,
    * `close:<n>` window n closed as its close button closes it, `keep` the app kept going with every window closed, `say` each window's geometry logged).
    * Windows kept under names (`Window.name`, QtWindowRestoreSpec): `named:<name>:<path>` a window opened under a name,
    * `named-max:<name>:<path>` one opened maximised, `where` each window's name, screen, size and being maximised logged
    * ("[windows] pid 4242 window 2 name w2 screen DP-2 size 900x600 maximized true"), `remember` the windows after the
    * first kept as a session (a setting), `await:<file>` the steps after it held until the file is there, and `quit` the
    * app ended as its menu ends it; with `--reopen=1` the windows
    * remembered are opened again as the app starts, each under its name at its geometry. */
  def setup(): Unit = {
    if (Tray.supported) Tray.show(TrayImage.disc(Theme.accent(), 64), "Windows demo").foreach { t =>
      t.menu := List(MenuItem("New window", () => open()), MenuItem.separator, MenuItem("Quit", () => sys.exit(0)))
    }
    Window.onRunFailed { (w, t) =>
      Platform.log("[windows] pid " + pid + " window " + w.number + " run failed: " + t.getMessage)
      if (Platform.launchArg("onfail") == "close") w.close() else Window.showRunFailed(w, t)
    }
    // what a launch handed over told the app (`--tell=`), and what `launchArg` reads of it from then
    Platform.onLaunch(params => params.toList.sorted.foreach((k, v) => Platform.log("[windows] pid " + pid + " told " + k +
      "=" + v + " launchArg " + Platform.launchArg(k))))
    val steps = Platform.launchArg("auto").split(',').toList.filter(_.nonEmpty)
    def step(left: List[String]): Unit = left match {
      case s :: rest =>
        Platform.log("[windows] pid " + pid + " step " + s)
        if (s.startsWith("open:")) Platform.openWindow(s.drop(5))
        else if (s.startsWith("close:")) Window.all.find(_.number.toString == s.drop(6)).foreach(_.close())
        else if (s.startsWith("named:") || s.startsWith("named-max:")) s.split(':') match {
          case Array(how, name, path) => Platform.openWindow(path, if (how == "named-max")
            Some(everyui.WindowGeometry(0, 0, 900, 600, maximized = true, screen = "")) else None, name)
          case _ => ()
        }
        else if (s == "where") Window.all.foreach(w => w.geometry().foreach(g => Platform.log("[windows] pid " + pid +
          " window " + w.number + " name " + (if (w.name.isEmpty) "-" else w.name) + " screen " + g.screen + " size " +
          g.width + "x" + g.height + " maximized " + g.maximized)))
        else if (s == "remember") Platform.saveSetting(Session, Window.all.drop(1).flatMap(w => w.geometry().map(g =>
          List(w.name, w.within(Platform.path()), g.width, g.height, g.maximized, g.screen).mkString("|"))).mkString(";"))
        else if (s == "quit") Platform.quit()
        else if (s == "keep") Windows.keepRunning(true)
        else if (s == "say") Window.all.foreach(w => Platform.log("[windows] pid " + pid + " window " + w.number +
          " geometry " + w.geometry().fold("none")(g => g.x + "," + g.y + "," + g.width + "," + g.height + "," + g.maximized +
          "," + g.screen)))
        // `await:<file>`: the steps after it held until the file is there (a check doing its part meanwhile)
        if (s.startsWith("await:")) {
          val gate = new java.io.File(s.drop(6))
          def held(): Unit = if (gate.exists) step(rest) else Platform.after(0.2, () => held())
          held()
        }
        else Platform.after(0.6, () => step(rest))
      case Nil => Platform.log("[windows] pid " + pid + " steps done, open " + Window.all.map(_.number).mkString(" "))
    }
    // `--reopen=1`: the windows `remember` kept opened again, each under its name where it was
    if (Platform.launchArg("reopen") == "1") Platform.after(0.0, () =>
      Platform.setting(Session).split(';').map(_.split('|')).foreach {
        case Array(name, path, w, h, max, screen) if w.toIntOption.nonEmpty && h.toIntOption.nonEmpty =>
          Platform.openWindow(path, Some(everyui.WindowGeometry(0, 0, w.toInt, h.toInt, max == "true", screen)), name)
        case _ => ()
      })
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
    // (a named window titled by its name, as a check finds it among the compositor's windows)
    if (here.name.nonEmpty) Platform.setTitle("Windows demo " + here.name)
    said()
    Windows.primary.attach(_ => if (here.isOpen) said())
    here.onClose(() => Platform.log("[windows] pid " + pid + " window " + here.number + " closed"))
    if (where.startsWith("/fail/")) throw new IllegalStateException("the demo's window at " + where + " fails")
    if (where.startsWith("/slow/gate/")) {
      val gate = new java.io.File(Platform.launchArg("gate"))
      while (!gate.exists) Thread.sleep(20L)
    } else if (where.startsWith("/slow/"))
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
