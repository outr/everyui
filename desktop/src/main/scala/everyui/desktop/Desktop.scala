package everyui.desktop

import javafx.scene.Scene
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle
import javafx.stage.Stage
import everyui.Window
import everyui.render.{FxWindow, Host, WindowLeave}
import everyui.window.{Relaunch, Windows}

import java.io.File

/** The desktop launcher an app's `main` calls: a JavaFX window whose scene root is the render root, the app's `setup`
  * once, then `run` for the window.
  *
  * {{{
  *   --size=1920x1080       the window's content size (default: the last window's as it closed, else 1920x1080)
  *   --position=100,80      where the window goes on the screen (default: the last window's for the primary; the
  *                          window manager's choice for another)
  *   --freeze=0.434         step the animation that far on a virtual clock and stop (tools/check.sh)
  *   --screenshot=out.png   with --freeze: save the frozen frame, then exit
  *   --assets=dir           where images/ and fonts/ are (default: assets); a face not in its fonts/ is read from
  *                          the classpath (everyui/fonts/, in the backend's jar)
  *   --path=/somewhere      the path to start at, as a page's address would be
  *   --maximized            the window shown maximised (its size and place what it is restored to)
  *   --headless=1           no window shown: the app runs in the background (a tray icon, `everyui.tray.Tray`)
  *   --new-window           a new window of the running app (a desktop file's New Window action)
  * }}}
  *
  * Every other `--name=value` reaches the app as `Platform.launchArg(name)`. `icon` is an image under the assets. `id` is the app's desktop file's name (`<id>.desktop`), which its
  * windows are grouped under (X11's WM_CLASS, which JavaFX's windows have under Wayland too, through XWayland); the
  * title makes one where it is "" ("Voidcraft Client" is `voidcraft-client`). `relaunch` is what a launch does where
  * the app runs already (`everyui.window.Windows`): by default the running app opens a new window, and this launch
  * ends there and then, before JavaFX starts.
  *
  * Every window of the app is in this process (`everyui.Window`): `Platform.openWindow`, a launch handed to it and the
  * desktop file's New Window open one beside the window acting, its content made by `run` with it acting
  * (`Window.current`, which `ui`, `Platform.path` and the focus are of). `setup` is what the app does once, before its
  * first window's `run`: its services, its tray, its settings. The app ends with its last window, unless a tray icon
  * keeps it going.
  *
  * `run` is where the app goes on: it runs on JavaFX's thread once the desktop is up. The thread that called `launch`
  * must not wait for it. On macOS in a native image that thread is the process's first, which AppKit, and so JavaFX
  * and a tray icon, need free: `main` waiting on a latch `run` counts down holds the desktop back for as long as it
  * waits (on the JVM `main` is another thread, and it works). Do what follows in `run`, and let `main` return; JavaFX's threads keep the app alive. Where
  * the desktop has not started a few seconds on in that case, `launch` says so. */
object Desktop {
  def launch(args: Array[String], title: String, icon: String, id: String = "",
             relaunch: Relaunch = Relaunch.NewWindow, setup: () => Unit = () => ())(run: () => Unit): Unit = {
    def arg(name: String): Option[String] =
      args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }

    Host.app = title
    Windows.id = if (id.nonEmpty) id else Windows.idOf(title)
    // what the network client says it is (its User-Agent), where the app has not said: its title and build
    if (!everyui.network.UserAgent.named) everyui.network.UserAgent.name(title.trim.replace(' ', '-'), arg("build").getOrElse(""))
    // where the sealed records go (everyui.secure.SealedStore), where the app has not said: beside its other files
    if (everyui.secure.SealedStore.directory.isEmpty) everyui.secure.SealedStore.directory =
      new java.io.File(new java.io.File(System.getProperty("user.home"), "." + Host.app.toLowerCase), "sealed").getPath
    Windows.args = args.toSeq
    Host.args = args.collect { case a if a.startsWith("--") && a.contains('=') =>
      val eq = a.indexOf('='); a.substring(2, eq) -> a.substring(eq + 1) }.toMap
    if (!Windows.elect(relaunch)) sys.exit(0)
    // the app's windows share its values: each reaction runs in the window that attached it
    Window.reactionsInWindows(true)
    val ((width, height), at) = Windows.geometry((1920.0, 1080.0))
    Host.freeze = arg("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.screenshot = arg("screenshot").getOrElse("")
    Host.assets = new File(arg("assets").getOrElse("assets"))
    FxWindow.startPath = arg("path").getOrElse("")
    Desktop.title = title
    Desktop.icon = icon
    content = run

    val started = new java.util.concurrent.atomic.AtomicBoolean(false)
    if (Desktop.nativeMac) Desktop.watchStart(started)
    javafx.application.Platform.startup(() => {
      started.set(true)
      // memory pressure heard, and the backend's caches let go at it, whether or not the app listens
      everyui.render.Host.watchMemory()
      // what runs that were killed left of theirs in the temporary directory
      everyui.render.FileAccess.clearLeftovers()
      everyui.network.UserAgent.runsOn(System.getProperty("os.name", "") + "; JavaFX " +
        System.getProperty("javafx.runtime.version", System.getProperty("javafx.version", "")))
      Desktop.named(Windows.id)
      // the app goes on with no window shown while something keeps it (a tray icon), else ends with its last window
      javafx.application.Platform.setImplicitExit(false)
      val first = FxWindow.current
      val stage = made(first, width, height)
      at.foreach { (x, y) =>
        stage.setX(x.toDouble)
        stage.setY(y.toDouble)
      }
      // what other launches ask of the app from now on: a window opened in this process, the one acting brought forward
      Windows.openAt = (path, geometry, name) => {
        opened(path, geometry, name)
        true
      }
      Windows.raise = () => Option(FxWindow.current.stage).foreach { s =>
        s.setIconified(false)
        s.toFront()
      }
      Windows.tell = params => everyui.render.Platform.toldLaunch(params)
      Windows.shown = () => Window.all.exists(w => Option(FxWindow.of(w).stage).exists(_.isShowing))
      Windows.keeping = on => everyui.tray.Tray.keeping = on
      Windows.ready(f => javafx.application.Platform.runLater(() => f()))
      // `--maximized`: shown maximised
      if (args.contains("--maximized")) stage.setMaximized(true)
      // in the background, its window never shown
      if (!arg("headless").contains("1")) stage.show()

      first.window.within {
        first.window.root
        setup()
        run()
      }
    })
  }

  private var title: String = "EveryUI"
  private var icon: String = ""
  // what makes a window's content: the launch's `run`
  private[everyui] var content: () => Unit = () => ()

  /** `w`'s stage, scene and render root made, `width` by `height`, not shown: its title and icon the app's; moved to a
    * screen of another number of pixels to the pixel, its words placed again; its close guarded (`WindowLeave`); its
    * being minimised away and restored back (`Presence`), its focus, and its closing (its size and place kept for the
    * next launch, the app told and what is in it taken apart; the app ended with its last window, unless something
    * keeps it going); an event in it making it the window acting; its keys heard. */
  private def made(w: FxWindow, width: Double, height: Double): Stage = {
    val root = new everyui.render.RelatedPane()
    // The render root is a viewport: content past its edges is clipped, as on every other backend.
    val clip = new Rectangle()
    clip.widthProperty.bind(root.widthProperty)
    clip.heightProperty.bind(root.heightProperty)
    root.setClip(clip)
    val scene = new Scene(root, width, height, Color.WHITE)
    w.root = root
    w.scene = scene
    val stage = new Stage()
    w.stage = stage
    stage.setTitle(title)
    val iconFile = new File(Host.assets, icon)
    if (iconFile.exists) stage.getIcons.add(new javafx.scene.image.Image(iconFile.toURI.toString))
    stage.setScene(scene)
    stage.outputScaleYProperty.addListener((_: javafx.beans.Observable) => Host.rescreened())
    WindowLeave.watch(stage, w.window)
    scene.addEventFilter(javafx.scene.input.InputEvent.ANY, (_: javafx.scene.input.InputEvent) => Window.act(w.window))
    stage.iconifiedProperty.addListener((_, _, iconified) =>
      if (iconified.booleanValue) w.presence.hidden() else w.presence.shown())
    stage.focusedProperty.addListener((_, _, focused) => {
      if (focused.booleanValue) Window.act(w.window)
      w.facts.focusNow(focused.booleanValue)
    })
    stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_HIDDEN, (_: javafx.stage.WindowEvent) => if (w.window.isOpen) {
      Windows.closed(stage.getX.round.toInt, stage.getY.round.toInt, scene.getWidth.round.toInt,
        scene.getHeight.round.toInt)
      w.window.within(w.facts.closing())
      Window.closed(w.window)
      if (Window.all.isEmpty && !everyui.tray.Tray.keeping) javafx.application.Platform.exit()
    })
    w.window.closer = () => stage.fireEvent(new javafx.stage.WindowEvent(stage, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST))
    w.window.raiser = () => {
      stage.setIconified(false)
      stage.show()
      stage.toFront()
    }
    everyui.render.Platform.hearIn(w)
    // its place followed (`Window.geometry`): moved, resized, maximised, on another screen
    def placed(): Unit = if (w.window.isOpen) {
      val screen = screenOf(stage.getX, stage.getY, stage.getWidth, stage.getHeight)
      if (!stage.isMaximized) w.normal = Some((stage.getX.round.toInt, stage.getY.round.toInt, scene.getWidth.round.toInt,
        scene.getHeight.round.toInt))
      val (x, y, width, height) = w.normal.getOrElse((stage.getX.round.toInt, stage.getY.round.toInt,
        scene.getWidth.round.toInt, scene.getHeight.round.toInt))
      val now = Some(everyui.WindowGeometry(x, y, width, height, stage.isMaximized, screen))
      if (w.window.placed() != now) w.window.placed @= now
    }
    List[javafx.beans.Observable](stage.xProperty, stage.yProperty, stage.maximizedProperty, scene.widthProperty,
      scene.heightProperty).foreach(_.addListener((_: javafx.beans.Observable) => placed()))
    stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_SHOWN, (_: javafx.stage.WindowEvent) => placed())
    stage
  }

  // the screen a window's rectangle is on, by a name that stays while the screen is there: its bounds
  private def screenOf(x: Double, y: Double, width: Double, height: Double): String = {
    val on = javafx.stage.Screen.getScreensForRectangle(x, y, math.max(1.0, width), math.max(1.0, height))
    nameOf(if (on.isEmpty) javafx.stage.Screen.getPrimary else on.get(0))
  }
  private def nameOf(s: javafx.stage.Screen): String = {
    val b = s.getBounds
    b.getWidth.round.toString + "x" + b.getHeight.round + "+" + b.getMinX.round + "+" + b.getMinY.round
  }

  /** Another window of the app at `path` ("" its own start), in this process: the size of the window acting and, where
    * it is shown, 32 pixels below and to the right of it; its content made by the launch's `run` with it acting, then
    * shown. The window. */
  private[everyui] def opened(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Window = {
    val from = FxWindow.current
    val was = Option(from.stage).filter(_ => from.window.isOpen)
    val (width, height) = geometry.map(g => (g.width.toDouble, g.height.toDouble)).filter((w, h) => w > 0 && h > 0)
      .orElse(was.map(s => (s.getScene.getWidth, s.getScene.getHeight)).filter((w, h) => w > 0 && h > 0))
      .getOrElse((1920.0, 1080.0))
    val w = FxWindow.made(path)
    // (its name kept for the app: JavaFX places its windows through X11, XWayland under Wayland, where a session's
    // place is the window's own)
    w.window.named = name
    val stage = made(w, width, height)
    geometry match {
      // where a session kept it: on its screen, else the primary, held on it; maximised or not
      case Some(g) =>
        val screens = javafx.stage.Screen.getScreens
        var on = javafx.stage.Screen.getPrimary
        screens.forEach(s => if (nameOf(s) == g.screen) on = s)
        val free = on.getVisualBounds
        val fits = (math.min(width, free.getWidth), math.min(height, free.getHeight))
        stage.setX(math.max(free.getMinX, math.min(g.x.toDouble, free.getMaxX - fits._1)))
        stage.setY(math.max(free.getMinY, math.min(g.y.toDouble, free.getMaxY - fits._2)))
        if (g.maximized) stage.setMaximized(true)
      case None => was.filter(_.isShowing).foreach { s =>
        stage.setX(s.getX + 32.0)
        stage.setY(s.getY + 32.0)
      }
    }
    w.window.within(w.window.root)
    // its content: where `run` throws, the window is still shown, as `Window.onRunFailed` has it
    val failed = try {
      w.window.within(content())
      None
    }
    catch { case scala.util.control.NonFatal(t) => Some(t) }
    stage.show()
    failed.foreach(t => Window.runFailed(w.window, t))
    w.window
  }

  // the app's id as Glass's name for it, which its windows' class is made of on Linux (WM_CLASS); JavaFX says "java"
  // where nobody names it. Glass is JavaFX's own, not exported where JavaFX is on the module path: there, it stays so.
  private def named(id: String): Unit =
    try {
      val glass = Class.forName("com.sun.glass.ui.Application")
      glass.getMethod("setName", classOf[String]).invoke(glass.getMethod("GetApplication").invoke(null), id)
    }
    catch { case _: Throwable => () }

  // a native image on macOS, where `main` is the first thread
  private def nativeMac: Boolean =
    System.getProperty("org.graalvm.nativeimage.imagecode") == "runtime" &&
      System.getProperty("os.name", "").toLowerCase.startsWith("mac")

  // said where the desktop has not started five seconds on: the thread that called `launch` waiting for it
  private def watchStart(started: java.util.concurrent.atomic.AtomicBoolean): Unit = {
    val t = new Thread(() => {
      Thread.sleep(5000L)
      if (!started.get()) System.err.println("[everyui] the desktop has not started 5 s after Desktop.launch: on macOS " +
        "in a native image the thread that called it is the first, which JavaFX needs; do what follows in launch's " +
        "`run` and return from main, rather than wait for it there")
    }, "everyui-desktop-start-watch")
    t.setDaemon(true)
    t.start()
  }
}
