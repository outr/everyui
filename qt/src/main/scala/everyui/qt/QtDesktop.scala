package everyui.qt

import everyui.Window
import everyui.app.LeaveGuards
import everyui.render.Platform
import everyui.window.{Relaunch, Windows}

import java.io.File

/** The Qt launcher an app's `main` calls: the Qt layer and its first window, EveryUI's faces registered with it, the
  * app's `setup` once and its `run` for the window, then the loop until the last window has closed.
  *
  * {{{
  *   --size=1920x1080       the window's content size (default: the last window's as it closed, else 1920x1080)
  *   --position=100,80      where the window goes on the screen (default: the last window's for the primary; the
  *                          window manager's choice for another, and always under Wayland, which lets no app choose)
  *   --freeze=0.434         step the animation that far on a virtual clock and stop
  *   --screenshot=out.png   with --freeze (or shotafter=), save the frozen frame, then exit
  *   --assets=dir           where images/ and fonts/ are (default: assets)
  *   --path=/somewhere      the path to start at, as a page's address would be
  *   --maximized            the window shown maximised (its size and place what it is restored to)
  *   --window-name=main     the name the window is kept under between runs (`Window.name`): where the compositor keeps
  *                          one (Wayland's session management), back on its screen, its place, size and state
  *   --headless=1           no window shown: the app runs in the background (a tray icon)
  *   --new-window           a new window of the running app (a desktop file's New Window action)
  *   --walk=steps           the app driven through the layer's own hooks, never the system's input (QtWalk)
  * }}}
  *
  * Every other `--name=value` reaches the app as `Platform.launchArg(name)`. `icon` is an image under the assets. `id` is
  * the app's desktop file's name (`<id>.desktop`), which its windows are grouped under (Wayland's app_id, X11's
  * WM_CLASS); the title makes one where it is "" ("Voidcraft Client" is `voidcraft-client`). `relaunch` is what a launch
  * does where the app runs already (`everyui.window.Windows`): by default the running app opens a new window and the
  * launch ends.
  *
  * Every window of the app is in this process (`everyui.Window`): `Platform.openWindow`, a launch handed to it and the
  * desktop file's New Window open one beside the window acting, and `run` makes its content with it acting
  * (`Window.current`, which `ui`, `Platform.path` and the focus are of). `setup` is what the app does once, before its
  * first window's `run`: its services, its tray, its settings. Both are called on the thread that draws; `launch`
  * returns once the last window has closed (unless something keeps the app going: a tray icon), and a launch handed to
  * the running app ends at once. */
object QtDesktop {
  def launch(args: Array[String], title: String, icon: String, id: String = "",
             relaunch: Relaunch = Relaunch.NewWindow, setup: () => Unit = () => ())(run: () => Unit): Unit = {
    def arg(name: String): Option[String] = args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }
    Host.app = title
    Windows.id = if (id.nonEmpty) id else Windows.idOf(title)
    // what the network client says it is (its User-Agent), where the app has not said: its title and build
    if (!everyui.network.UserAgent.named) everyui.network.UserAgent.name(title.trim.replace(' ', '-'), arg("build").getOrElse(""))
    // where the sealed records go (everyui.secure.SealedStore), where the app has not said: its data directory
    if (everyui.secure.SealedStore.directory.isEmpty) everyui.secure.SealedStore.directory =
      new java.io.File(Settings.directory("data"), "sealed").getPath
    Windows.args = args.toSeq
    Host.args = args.collect { case a if a.startsWith("--") && a.contains('=') =>
      val eq = a.indexOf('='); a.substring(2, eq) -> a.substring(eq + 1) }.toMap
    if (!Windows.elect(relaunch)) sys.exit(0)
    // the app's windows share its values: each reaction runs in the window that attached it
    Window.reactionsInWindows(true)
    val ((width, height), at) = Windows.geometry((1920.0, 1080.0))
    QtWindow.startWidth = width
    QtWindow.startHeight = height
    QtWindow.startPath = arg("path").getOrElse("")
    Host.freeze = arg("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.screenshot = arg("screenshot").getOrElse("")
    Host.assets = new File(arg("assets").getOrElse("assets")).getAbsolutePath
    content = run
    maximized = args.contains("--maximized")
    // the window made and its loop run on the thread that draws: this one on Scala Native, one of its own on the JVM
    Abi.onGuiThread(() => started(title, icon, width, height, at, arg, setup, run))
  }

  // what makes a window's content: the launch's `run`
  private[qt] var content: () => Unit = () => ()
  // `--maximized`
  private var maximized = false
  /** The app is quitting (`Platform.quit`): its windows closing as it ends are not closed for good by the person, and
    * what the compositor keeps of them is kept. */
  @volatile private[everyui] var quitting = false
  /** Seconds after the first paint the web engine's start and Qt Multimedia's backend wait at most for the app's first
    * content, where it has said it will tell (`everyui.app.FirstContent`): a launch that shows something else first (a
    * sign-in screen) has them from then. */
  var contentWait: Double = 4.0

  // instructions as `--measure=1` says them: in millions, -1 where they are not counted
  private def millions(n: Double): String = (if (n < 0.0) -1L else math.round(n / 1e6)).toString

  private def started(title: String, icon: String, width: Double, height: Double, at: Option[(Int, Int)],
                      arg: String => Option[String], setup: () => Unit, run: () => Unit): Unit = {
    Host.drawing = Thread.currentThread()
    everyui.render.WebGuest.prepare()
    Abi.eui_app_id(Windows.id)
    // `--measure=1`: the first window's build timed, from Qt up to its loop, and the loop's turns recorded from then (QtWalk)
    val measuring = arg("measure").contains("1")
    // (and how long of eui_init this thread waited for a CPU: the machine's load, not Qt's start, QtLaunchSpec)
    val waitedBefore = if (measuring) Progress.waitedHere() else 0L
    // (and the work done, in instructions, counted from here: the same under any load, which QtLaunchSpec holds)
    if (measuring) Abi.eui_instructions()
    // the compositor's session of the app's named windows, resumed (WindowSession)
    WindowSession.resume()
    if (Abi.eui_init(title, width.toInt, height.toInt) != 0) {
      System.err.println("[everyui] the Qt layer did not start")
      System.exit(1)
    }
    val initWork = if (measuring) Abi.eui_instructions() else 0.0
    val initWaited = if (measuring) Progress.waitedHere() - waitedBefore else 0L
    // memory pressure heard, and the layer's pictures cut down at it, whether or not the app listens
    Platform.watchMemory()
    val up = Abi.eui_now()
    // and Qt's own start: eui_init's time, its QApplication's, the renderer, and quick's check and first window (DESIGN.md:
    // "The quick renderer's first window")
    val upSince = if (measuring) sinceStart() else 0L
    everyui.network.UserAgent.runsOn(System.getProperty("os.name", "Linux") + "; " + Host.getStr(0L, Ids.Toolkit))
    at.foreach((x, y) => Abi.eui_window_place(0L, x, y))
    Option(new File(Host.assets, "fonts").listFiles()).getOrElse(Array.empty[File])
      .filter(f => f.getName.endsWith(".ttf") || f.getName.endsWith(".otf"))
      .foreach(f => Platform.fontFile(f.getAbsolutePath))
    val iconFile = new File(Host.assets, icon)
    if (iconFile.isFile) Host.setStr(0L, Ids.Icon, iconFile.getAbsolutePath)

    // what other launches ask of the app from now on: a window opened in this process, the one acting brought forward
    Windows.openAt = (path, geometry, name) => {
      opened(path, geometry, name)
      true
    }
    Windows.raise = () => {
      val w = QtWindow.current
      if (w.root != 0L) Abi.eui_window(w.root, 0, 0, 2)
    }
    Windows.tell = params => Platform.toldLaunch(params)
    Window.activation = token => Abi.eui_activation_token(token)
    Windows.shown = () => QtWindow.all.exists(_.facts5(4) != 0.0)
    Windows.keeping = on => Abi.eui_keep_running(if (on) 1 else 0)
    Windows.ready(Platform.later)

    // the first window: the layer's own, its content made by `run` with it acting
    val first = QtWindow.current
    wire(first)
    first.window.within {
      first.window.root
      Platform.setTitle(title)
    }
    if (arg("headless").contains("1")) Abi.eui_window(first.root, 0, 0, 0)
    // `--maximized`: shown maximised (its size and place still what it is restored to)
    if (Host.args.contains("maximized") || QtDesktop.maximized) Abi.eui_window_restore(first.root, 0, 0, 0, 0, 1, 0, "")
    // `--window-name=`: kept under that name, and put back where the compositor kept it (before it is first shown)
    arg("window-name").foreach(n => WindowSession.named(first, n))
    // `--measure=1`: how long after the process began the window was first drawn
    if (measuring) first.onWindow(Ids.FirstPaint, (painted, _, _) => {
      QtWalk.paintedAt = painted
      val work = Abi.eui_instructions()
      Platform.log("[measure] first paint " + sinceStart() + " ms after the process began, " + Progress.waitedStarting() +
        " ms of it waiting for a CPU, work " + QtDesktop.millions(work))
    })
    // After the first window's first paint, each on a turn of its own: half a second on, the web engine started ahead of
    // the first guest (WebGuest.warm: where the build has one and the app has not said otherwise), and a second after
    // that (half a second where it was not), Qt Multimedia's backend made, where it has been asked for, on a thread of its
    // own (AudioAccess.prepare: not beside the engine's start, as both start the GPU's libraries). Where the app has said
    // it will tell when its first content is drawn (FirstContent.expect), neither starts before it is (a moment after
    // it, on a turn of its own), nor waits past `contentWait` after the first paint: the engine's start holds the thread
    // that draws 0.5 s and more, and half a second after the first paint it landed between a chat's first paint and its
    // transcript (Voidcraft on raster: "chat drawn" 3,312 ms after the process began, 2,883 before the engine was started
    // ahead). Five seconds in at the latest for the backend (a window never drawn: `--headless=1`, a tray), never the
    // engine.
    var prepared = false
    def prepare(): Unit = if (!prepared) {
      prepared = true
      everyui.render.AudioAccess.prepare()
    }
    var warming = false
    def warm(painted: Double): Unit = if (!warming) {
      warming = true
      val began = Abi.eui_now()
      val warmed = everyui.render.WebGuest.warm()
      if (measuring && warmed) Platform.log("[measure] web engine warmed in " + math.round(Abi.eui_now() - began) +
        " ms, " + math.round(began - painted) + " ms after the first paint")
      Platform.after(if (warmed) 1.0 else 0.5, () => prepare())
    }
    first.onWindow(Ids.FirstPaint, (painted, _, _) => {
      Platform.after(0.5, () => everyui.app.FirstContent.whenDrawn(() => warm(painted)))
      Platform.after(QtDesktop.contentWait, () => everyui.app.FirstContent.stopWaiting())
    })
    Platform.after(5.0, () => everyui.app.FirstContent.whenDrawn(() => prepare()))
    // (a window never drawn waits for nothing past that)
    Platform.after(5.0 + QtDesktop.contentWait, () => everyui.app.FirstContent.stopWaiting())

    val building = Abi.eui_now()
    first.window.within {
      setup()
      run()
    }
    // its place as it is first shown
    Platform.later(() => placed(first))
    arg("walk").foreach(QtWalk.start)
    everyui.debug.Debug.launch()
    if (measuring) {
      val builtWork = Abi.eui_instructions()
      Platform.log("[measure] Qt up: " + Abi.eui_start_report() + ", " + upSince + " ms after the process began, init waited " +
        initWaited + " ms for a CPU, work " + QtDesktop.millions(initWork) + " up " + QtDesktop.millions(builtWork) + " built")
      val now = Abi.eui_now()
      Platform.log("[measure] first window built in " + math.round(now - up) + " ms (its content " +
        math.round(now - building) + " ms), " + sinceStart() + " ms after the process began" + ", words " + Abi.eui_text_report())
      Abi.eui_turns_record(1)
    }
    // what runs that were killed left of theirs in the temporary directory
    everyui.render.FileAccess.clearLeftovers()
    // a loop ended by anything but the app quitting (Qt ends it where its platform fails) ends the process with that
    // code, not 0 as if the app had quit, so what launched it hears it failed. Its X server gone, the layer has ended the
    // process already, with DisplayGoneStatus (everyui_display.cpp)
    val ended = Abi.eui_run()
    if (ended != 0) {
      System.err.println("everyui: the window system ended the app (" + ended.toString + ")")
      sys.exit(ended)
    }
  }

  // how long ago the process began, in ms (/proc: its start in clock ticks since the boot, and the time since the boot)
  private def sinceStart(): Long = {
    def read(p: String) = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8")
    val began = read("/proc/self/stat").split(')').last.trim.split(" ")(19).toDouble / 100.0
    val now = read("/proc/uptime").split(" ")(0).toDouble
    math.round((now - began) * 1000.0)
  }

  /** `w`'s own events heard: its focus, its being minimised (away) and restored (back: `Presence`), its closing (its size
    * and place kept for the next launch, the app told, and what is in it taken apart), and what guards its closing
    * (`Platform.leaveGuard`: held while one answers true, Stay or Leave put up in it); and how the app closes and raises
    * it (`Window.close`, `Window.raise`). */
  private[qt] def wire(w: QtWindow): Unit = {
    w.onWindow(Ids.WindowFocus, (a, _, _) => w.facts.focusNow(a != 0.0))
    w.onWindow(Ids.Presence, (a, _, _) => if (a == 0.0) w.presence.hidden() else w.presence.shown())
    w.onWindow(Ids.Placed, (_, _, _) => placed(w))
    w.onWindow(Ids.Close, (a, _, _) => if (a == 1.0) {
      val (x, y, width, height, _) = geometry(w.root)
      Windows.closed(x, y, width, height)
      // a named window closed for good while the app goes on with another open: forgotten, as the person closed it
      // (quitting, and the last window closing, which ends the app, keep every name)
      if (w.window.name.nonEmpty && !quitting && QtWindow.all.exists(o => (o ne w) && o.window.isOpen && o.root != 0L))
        WindowSession.forget(w.window.name)
      w.window.within(w.facts.closing())
      Window.closed(w.window)
      QtWindow.forget(w)
    })
    w.closeAsked = () => w.window.within(LeaveGuards.guarded() && {
      LeaveGuards.ask().map(leave => if (leave) Abi.eui_window(w.root, 0, 0, 3)).start()
      true
    })
    w.window.closer = () => Abi.eui_window(w.root, 0, 0, 4)
    w.window.raiser = () => Abi.eui_window(w.root, 0, 0, 2)
    w.window.forgetter = () => WindowSession.forget(w.window.name)
  }

  /** `w`'s place as the layer says it now (`Window.geometry`), told where it changed. */
  private[qt] def placed(w: QtWindow): Unit = if (w.root != 0L && w.window.isOpen) {
    val out = new Array[Double](5)
    Abi.eui_window_frame(w.root, out)
    val now = Some(everyui.WindowGeometry(out(0).toInt, out(1).toInt, out(2).toInt, out(3).toInt, out(4) != 0.0,
      Abi.eui_window_screen(w.root)))
    if (w.window.placed() != now) w.window.placed @= now
  }

  /** Where window `root` is, its content's size, and whether it is shown. */
  private def geometry(root: Long): (Int, Int, Int, Int, Boolean) = {
    val out = new Array[Int](5)
    Abi.eui_window_geometry(root, out)
    (out(0), out(1), out(2), out(3), out(4) != 0)
  }

  /** Another window of the app at `path` ("" its own start), in this process: the size of the window acting and, where
    * that is shown, 32 pixels below and to the right of it; its content made by the launch's `run` with it acting, then
    * shown. Named (`name`), it is kept under the name, and put back where the compositor kept it, before it is shown
    * (WindowSession). The window. */
  private[qt] def opened(path: String, at: Option[everyui.WindowGeometry] = None, name: String = ""): Window = {
    val from = QtWindow.current
    val (x, y, width, height, shown) = if (from.root != 0L && from.window.isOpen) geometry(from.root)
      else (0, 0, QtWindow.startWidth.toInt, QtWindow.startHeight.toInt, false)
    val w = QtWindow.made(path, if (width > 0) width.toDouble else QtWindow.startWidth,
      if (height > 0) height.toDouble else QtWindow.startHeight)
    wire(w)
    w.window.within {
      w.window.root
      at match {
        // where a session kept it: its size, its place on its screen (else the primary's), maximised or not
        case Some(g) => Abi.eui_window_restore(w.root, g.x, g.y, g.width, g.height, if (g.maximized) 1 else 0, 1, g.screen)
        case None => if (shown) Abi.eui_window_place(w.root, x + 32, y + 32)
      }
      WindowSession.named(w, name)
      Platform.setTitle(Host.app)
    }
    // its content: where `run` throws, the window is still shown, as `Window.onRunFailed` has it
    val failed = try {
      w.window.within(content())
      None
    }
    catch { case scala.util.control.NonFatal(t) => Some(t) }
    // (opened from a choice in the tray: its token, which Qt hands over as the window shows)
    val leave = Window.offered()
    if (leave.nonEmpty) Window.activation(leave)
    Abi.eui_window(w.root, 0, 0, 1)
    failed.foreach(t => Window.runFailed(w.window, t))
    placed(w)
    w.window
  }
}
