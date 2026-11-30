package everyui.desktop

import javafx.scene.Scene
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle
import javafx.stage.Stage
import everyui.app.Presence
import everyui.render.{Host, WindowLeave}
import everyui.window.{Relaunch, Windows}

import java.io.File

/** The desktop launcher an app's `main` calls: a JavaFX window whose scene root is the render root, then `run`.
  *
  * {{{
  *   --size=1920x1080       the window's content size (default: the last window's as it closed, else 1920x1080)
  *   --position=100,80      where the window goes on the screen (default: the last window's for the primary; the
  *                          window manager's choice for another)
  *   --freeze=0.434         step the animation that far on a virtual clock and stop (tools/check.sh)
  *   --screenshot=out.png   with --freeze: save the frozen frame, then exit
  *   --assets=dir           where images/ and fonts/ are (default: assets)
  *   --path=/somewhere      the path to start at, as a page's address would be
  *   --headless=1           no window: the app runs in the background (a tray icon, `everyui.tray.Tray`)
  *   --new-window           a window of its own, where the app runs already (a desktop file's New Window action)
  * }}}
  *
  * Every other `--name=value` reaches the app as `Platform.launchArg(name)`, and a window it opens is launched with
  * them too. `icon` is an image under the assets. `id` is the app's desktop file's name (`<id>.desktop`), which its
  * windows are grouped under (X11's WM_CLASS, which JavaFX's windows have under Wayland too, through XWayland); the
  * title makes one where it is "" ("Voidcraft Client" is `voidcraft-client`). `relaunch` is what a launch does where
  * the app runs already (`everyui.window.Windows`): by default the running app opens a new window, and this launch
  * ends there and then, before JavaFX starts.
  *
  * `run` is where the app goes on: it runs on JavaFX's thread once the desktop is up. The thread that called `launch`
  * must not wait for it. On macOS in a native image that thread is the process's first, which AppKit, and so JavaFX
  * and a tray icon, need free: `main` waiting on a latch `run` counts down holds the desktop back for as long as it
  * waits (on the JVM `main` is another thread, and it works). Do what follows in `run`, and let `main` return; JavaFX's threads keep the app alive. Where
  * the desktop has not started a few seconds on in that case, `launch` says so. */
object Desktop {
  def launch(args: Array[String], title: String, icon: String, id: String = "",
             relaunch: Relaunch = Relaunch.NewWindow)(run: () => Unit): Unit = {
    def arg(name: String): Option[String] =
      args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }

    Host.app = title
    Windows.id = if (id.nonEmpty) id else Windows.idOf(title)
    Windows.args = args.toSeq
    Host.args = args.collect { case a if a.startsWith("--") && a.contains('=') =>
      val eq = a.indexOf('='); a.substring(2, eq) -> a.substring(eq + 1) }.toMap
    if (!Windows.elect(relaunch)) sys.exit(0)
    val ((width, height), at) = Windows.geometry((1920.0, 1080.0))
    Host.freeze = arg("freeze").flatMap(_.toDoubleOption).getOrElse(-1.0)
    Host.screenshot = arg("screenshot").getOrElse("")
    Host.assets = new File(arg("assets").getOrElse("assets"))
    Host.path = arg("path").getOrElse("")

    val started = new java.util.concurrent.atomic.AtomicBoolean(false)
    if (Desktop.nativeMac) Desktop.watchStart(started)
    javafx.application.Platform.startup(() => {
      started.set(true)
      Desktop.named(Windows.id)
      val root = new Pane()
      // The render root is a viewport: content past its edges is clipped, as on every other backend.
      val clip = new Rectangle()
      clip.widthProperty.bind(root.widthProperty)
      clip.heightProperty.bind(root.heightProperty)
      root.setClip(clip)
      val scene = new Scene(root, width, height, Color.WHITE)
      Host.root = root
      Host.scene = scene

      val stage = new Stage()
      stage.setTitle(title)
      val iconFile = new File(Host.assets, icon)
      if (iconFile.exists) stage.getIcons.add(new javafx.scene.image.Image(iconFile.toURI.toString))
      stage.setScene(scene)
      // moved to a screen of another number of pixels to the pixel, words are placed again, rounded to its pixels
      stage.outputScaleYProperty.addListener((_: javafx.beans.Observable) => Host.rescreened())
      at.foreach { (x, y) =>
        stage.setX(x.toDouble)
        stage.setY(y.toDouble)
      }
      WindowLeave.watch(stage)
      // a window minimised is one nobody is watching, as a page hidden is, and restored is somebody back; another
      // window in front of it, or its focus lost, is neither
      val presence = new Presence(() => everyui.render.Platform.away(), () => everyui.render.Platform.resumed())
      stage.iconifiedProperty.addListener((_, _, iconified) =>
        if (iconified.booleanValue) presence.hidden() else presence.shown())
      // its focus, which another window in front of it takes, and its closing, after which nothing of it is left: its
      // size and place kept for the next launch
      stage.focusedProperty.addListener((_, _, focused) => everyui.render.Platform.windowFocus(focused.booleanValue))
      stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_HIDDEN, (_: javafx.stage.WindowEvent) => {
        Windows.closed(stage.getX.round.toInt, stage.getY.round.toInt, scene.getWidth.round.toInt,
          scene.getHeight.round.toInt)
        everyui.render.Platform.closing()
      })
      // the app's other windows: one opened beside this, this brought forward, and what they ask of it from now on
      Windows.open = path => Desktop.opened(stage, path)
      Windows.raise = () => {
        stage.setIconified(false)
        stage.toFront()
      }
      Windows.shown = () => stage.isShowing
      Windows.ready(f => javafx.application.Platform.runLater(() => f()))
      // in the background, its window never shown, and going on with none shown
      if (arg("headless").contains("1")) javafx.application.Platform.setImplicitExit(false) else stage.show()

      run()
    })
  }

  /** Another window of the app at `path` ("" its own start): this process's command again (`java` with its options,
    * or the native image), the size of `stage` and, where it is shown, 32 pixels below and to the right of it. Whether
    * it started. */
  private def opened(stage: Stage, path: String): Boolean = {
    val scene = stage.getScene
    val size = Some((scene.getWidth.round.toInt, scene.getHeight.round.toInt)).filter((w, h) => w > 0 && h > 0)
    val at = if (stage.isShowing) Some((stage.getX.round.toInt + 32, stage.getY.round.toInt + 32)) else None
    Windows.start(Windows.command(self, path, size, at))
  }

  // this process's command, less the app's own arguments: ProcessHandle's say, else `java` with the class path
  private def self: List[String] = {
    val info = ProcessHandle.current().info()
    val own = Windows.args.toList
    val command = info.command().map[List[String]](c => c :: info.arguments().map[List[String]](_.toList).orElse(Nil))
      .orElse(Nil)
    if (command.nonEmpty && command.endsWith(own)) command.dropRight(own.length)
    else List(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java", "-cp",
      System.getProperty("java.class.path"), System.getProperty("sun.java.command", "").split(' ').head)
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
