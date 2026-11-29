package everyui.qt

import everyui.app.{LeaveGuards, Presence}
import everyui.render.Platform

import java.io.File

/** The Qt launcher an app's `main` calls: the Qt layer's window, EveryUI's faces registered with it, the app's `run`,
  * then the window's loop until it closes.
  *
  * {{{
  *   --size=1920x1080       the window's content size (default 1920x1080)
  *   --freeze=0.434         step the animation that far on a virtual clock and stop
  *   --screenshot=out.png   with --freeze (or shotafter=), save the frozen frame, then exit
  *   --assets=dir           where images/ and fonts/ are (default: assets)
  *   --path=/somewhere      the path to start at, as a page's address would be
  *   --headless=1           no window: the app runs in the background (a tray icon)
  *   --walk=steps           the app driven through the layer's own hooks, never the system's input (QtWalk)
  * }}}
  *
  * Every other `--name=value` reaches the app as `Platform.launchArg(name)`. `icon` is an image under the assets.
  * `run` is called on the thread that draws, before the loop starts; `launch` returns once the window has closed. */
object QtDesktop {
  def launch(args: Array[String], title: String, icon: String)(run: () => Unit): Unit = {
    def arg(name: String): Option[String] = args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }
    val (width, height) = arg("size").map(_.split('x')).collect { case Array(w, h) => (w.toDouble, h.toDouble) }
      .getOrElse((1920.0, 1080.0))
    Host.app = title
    Host.width = width
    Host.height = height
    Host.freeze = arg("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.screenshot = arg("screenshot").getOrElse("")
    Host.assets = new File(arg("assets").getOrElse("assets")).getAbsolutePath
    Host.args = args.collect { case a if a.startsWith("--") && a.contains('=') =>
      val eq = a.indexOf('='); a.substring(2, eq) -> a.substring(eq + 1) }.toMap
    Host.drawing = Thread.currentThread()
    everyui.render.WebGuest.prepare()
    Platform.currentPath = arg("path").getOrElse("")

    if (Host.str(title)(t => Abi.eui_init(t, width.toInt, height.toInt, Host.dispatch)) != 0) {
      System.err.println("[everyui] the Qt layer did not start")
      System.exit(1)
    }
    Option(new File(Host.assets, "fonts").listFiles()).getOrElse(Array.empty[File])
      .filter(f => f.getName.endsWith(".ttf") || f.getName.endsWith(".otf"))
      .foreach(f => Host.str(f.getAbsolutePath)(p => Abi.eui_load_font(p)))
    val iconFile = new File(Host.assets, icon)
    if (iconFile.isFile) Host.setStr(0L, Ids.Icon, iconFile.getAbsolutePath)
    Platform.setTitle(title)

    // its focus, which another window in front of it takes; minimised is away, and restored is back (Presence)
    val presence = new Presence(() => Platform.away(), () => Platform.resumed())
    Host.onWindow(Ids.WindowFocus, (a, _, _) => Platform.windowFocus(a != 0.0))
    Host.onWindow(Ids.Presence, (a, _, _) => if (a == 0.0) presence.hidden() else presence.shown())
    Host.onWindow(Ids.Close, (a, _, _) => if (a == 1.0) Platform.closing())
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
    Abi.eui_run()
  }
}
