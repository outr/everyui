package everyui.qt

import everyui.app.{LeaveGuards, Presence}
import everyui.render.Platform
import everyui.window.{Relaunch, Windows}

import java.io.File

/** The Qt launcher an app's `main` calls: the Qt layer's window, EveryUI's faces registered with it, the app's `run`,
  * then the window's loop until it closes.
  *
  * {{{
  *   --size=1920x1080       the window's content size (default: the last window's as it closed, else 1920x1080)
  *   --position=100,80      where the window goes on the screen (default: the last window's for the primary; the
  *                          window manager's choice for another, and always under Wayland, which lets no app choose)
  *   --freeze=0.434         step the animation that far on a virtual clock and stop
  *   --screenshot=out.png   with --freeze (or shotafter=), save the frozen frame, then exit
  *   --assets=dir           where images/ and fonts/ are (default: assets)
  *   --path=/somewhere      the path to start at, as a page's address would be
  *   --headless=1           no window: the app runs in the background (a tray icon)
  *   --new-window           a window of its own, where the app runs already (a desktop file's New Window action)
  *   --walk=steps           the app driven through the layer's own hooks, never the system's input (QtWalk)
  * }}}
  *
  * Every other `--name=value` reaches the app as `Platform.launchArg(name)`, and a window it opens is launched with
  * them too. `icon` is an image under the assets. `id` is the app's desktop file's name (`<id>.desktop`), which its
  * windows are grouped under (Wayland's app_id, X11's WM_CLASS); the title makes one where it is "" ("Voidcraft Client"
  * is `voidcraft-client`). `relaunch` is what a launch does where the app runs already (`everyui.window.Windows`): by
  * default the running app opens a new window and the launch ends. `run` is called on the thread that draws, before the
  * loop starts; `launch` returns once the window has closed, and a launch handed to the running app ends at once. */
object QtDesktop {
  def launch(args: Array[String], title: String, icon: String, id: String = "",
             relaunch: Relaunch = Relaunch.NewWindow)(run: () => Unit): Unit = {
    def arg(name: String): Option[String] = args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }
    Host.app = title
    Windows.id = if (id.nonEmpty) id else Windows.idOf(title)
    Windows.args = args.toSeq
    Host.args = args.collect { case a if a.startsWith("--") && a.contains('=') =>
      val eq = a.indexOf('='); a.substring(2, eq) -> a.substring(eq + 1) }.toMap
    if (!Windows.elect(relaunch)) sys.exit(0)
    val ((width, height), at) = Windows.geometry((1920.0, 1080.0))
    Host.width = width
    Host.height = height
    Host.freeze = arg("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.screenshot = arg("screenshot").getOrElse("")
    Host.assets = new File(arg("assets").getOrElse("assets")).getAbsolutePath
    Platform.currentPath = arg("path").getOrElse("")
    // the window made and its loop run on the thread that draws: this one on Scala Native, one of its own on the JVM
    Abi.onGuiThread(() => started(title, icon, width, height, at, arg, run))
  }

  private def started(title: String, icon: String, width: Double, height: Double, at: Option[(Int, Int)],
                      arg: String => Option[String], run: () => Unit): Unit = {
    Host.drawing = Thread.currentThread()
    everyui.render.WebGuest.prepare()
    Abi.eui_app_id(Windows.id)
    if (Abi.eui_init(title, width.toInt, height.toInt) != 0) {
      System.err.println("[everyui] the Qt layer did not start")
      System.exit(1)
    }
    at.foreach((x, y) => Abi.eui_window_place(x, y))
    Option(new File(Host.assets, "fonts").listFiles()).getOrElse(Array.empty[File])
      .filter(f => f.getName.endsWith(".ttf") || f.getName.endsWith(".otf"))
      .foreach(f => Abi.eui_load_font(f.getAbsolutePath))
    val iconFile = new File(Host.assets, icon)
    if (iconFile.isFile) Host.setStr(0L, Ids.Icon, iconFile.getAbsolutePath)
    Platform.setTitle(title)

    // the app's other windows: one opened beside this, this brought forward, and what they ask of it from now on
    Windows.open = opened
    Windows.raise = () => Abi.eui_window(0, 0, 2)
    Windows.shown = () => geometry._5
    Windows.ready(Platform.later)

    // its focus, which another window in front of it takes; minimised is away, and restored is back (Presence)
    val presence = new Presence(() => Platform.away(), () => Platform.resumed())
    Host.onWindow(Ids.WindowFocus, (a, _, _) => Platform.windowFocus(a != 0.0))
    Host.onWindow(Ids.Presence, (a, _, _) => if (a == 0.0) presence.hidden() else presence.shown())
    // closed: its size and place kept for the next launch, and the app told
    Host.onWindow(Ids.Close, (a, _, _) => if (a == 1.0) {
      val (x, y, w, h, _) = geometry
      Windows.closed(x, y, w, h)
      Platform.closing()
    })
    // its close asked of the app's guards (Platform.leaveGuard): held while one answers true, Stay or Leave put up
    Host.closeAsked = () => LeaveGuards.guarded() && {
      LeaveGuards.ask().map(leave => if (leave) Abi.eui_window(0, 0, 3)).start()
      true
    }
    if (arg("headless").contains("1")) Abi.eui_window(0, 0, 0)
    // `--measure=1`: how long after the process began the window was first drawn
    if (arg("measure").contains("1")) Host.onWindow(Ids.FirstPaint, (_, _, _) => {
      def read(p: String) = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8")
      val began = read("/proc/self/stat").split(')').last.trim.split(" ")(19).toDouble / 100.0
      val now = read("/proc/uptime").split(" ")(0).toDouble
      Platform.log("[measure] first paint " + math.round((now - began) * 1000.0) + " ms after the process began")
    })

    run()
    arg("walk").foreach(QtWalk.start)
    everyui.render.IdleAudit.start()
    Abi.eui_run()
  }

  /** Where the window is, its content's size, and whether it is shown. */
  private def geometry: (Int, Int, Int, Int, Boolean) = {
    val out = new Array[Int](5)
    Abi.eui_window_geometry(out)
    (out(0), out(1), out(2), out(3), out(4) != 0)
  }

  /** Another window of the app at `path` ("" its own start): this binary again, the size of this window and, where
    * it is shown, 32 pixels below and to the right of it, started apart from this process (`eui_spawn`) with none of
    * its files or sockets open, so that its lock and its bus connection end with it. Whether it started. */
  private def opened(path: String): Boolean = {
    val (x, y, w, h, shown) = geometry
    val command = Windows.command(Os.self(), path, if (w > 0 && h > 0) Some((w, h)) else None,
      if (shown) Some((x + 32, y + 32)) else None)
    Abi.eui_spawn(command.mkString("\u001f")) == 0
  }
}
