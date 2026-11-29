package everyui.window

import everyui.tray.DBusConnection
import reactify.*

import java.io.File

/** The app's windows on the desktop (the JavaFX and Qt backends): a process each, as each of a browser's windows is a
  * page of its own. `Platform.openWindow(path)` launches the app again at `path`, the size of this window and 32 pixels
  * below and to the right of it. The windows share only what a browser's share: the server, their own sockets to it,
  * and the settings files. The first launched is the primary: it alone shows the tray icon (`everyui.tray.Tray`) and
  * notifications, and hears a launch of the app again (`Relaunch`). Where it ends with others open, one of them takes
  * over and shows the tray in its place (`primary`).
  *
  * The primary is chosen by the session bus where there is one (Linux): it holds the well-known name `<id>.EveryUI`,
  * which the bus gives the first to ask and, as each holder goes, the next in line. Elsewhere (macOS, Windows, a Linux
  * with no session bus) by a lock file and a Unix socket in a directory of the app's own (`$XDG_RUNTIME_DIR/<id>/`, else
  * `<id>-<user>/` in the temporary directory): the lock's holder is the primary, and the next to get it takes over. */
object Windows {
  private val isPrimary: Var[Boolean] = Var(true)

  /** Whether this window's process is the app's primary: the first launched, or the one that took over as it ended.
    * True where none was chosen (`Relaunch.Independent`, or an app not started by a launcher). */
  val primary: Val[Boolean] = isPrimary

  /** The app's id (the launcher's `id`): its desktop file's name (`<id>.desktop`), its windows' class on Linux
    * (Wayland's app_id, X11's WM_CLASS), and its primary's name on the bus. */
  @volatile var id: String = "everyui"

  /** The launch's own arguments, which a window it opens is launched with too, less the launcher's. */
  @volatile private[everyui] var args: Seq[String] = Nil

  /** How a backend starts a window at a path ("" the app's own start), brings its own forward, and says whether its
    * own is shown (a tray's, or one launched with `--headless=1`, never is until the app shows it). */
  @volatile private[everyui] var open: String => Boolean = _ => false
  @volatile private[everyui] var raise: () => Unit = () => ()
  @volatile private[everyui] var shown: () => Boolean = () => false

  /** The id an app's title makes where it gives none: "Voidcraft Client" is `voidcraft-client`. */
  def idOf(title: String): String = {
    val made = title.toLowerCase.replaceAll("[^a-z0-9.-]+", "-").replaceAll("^-+|-+$", "")
    if (made.isEmpty) "everyui" else made
  }

  /** Whether `path` is one a window opens at: the app's own (`/w/3`), never another site's (`//host/…`), and with no
    * line breaks or other controls in it. */
  def valid(path: String): Boolean = path.startsWith("/") && !path.startsWith("//") && !path.exists(_.isControl)

  private def arg(name: String): Option[String] =
    args.collectFirst { case a if a.startsWith("--" + name + "=") => a.drop(name.length + 3) }

  // a check's run: by itself, and nothing of it remembered
  private def checking: Boolean = args.exists(a => a.startsWith("--freeze=") || a.startsWith("--screenshot=") ||
    a.startsWith("--walk="))

  /** The launcher's own arguments, which a window it opens is given afresh or not at all. */
  private val launcherOwn = Set("path", "size", "position", "headless", "new-window", "walk", "freeze", "screenshot",
    "measure")

  /** The command that launches another window of the app at `path` ("" its own start): `self` (the binary, or `java`
    * and its options), this launch's arguments less the launcher's own, `--new-window`, and the window's path, its
    * content's size and its place on the screen where known. */
  private[everyui] def command(self: Seq[String], path: String, size: Option[(Int, Int)],
                               at: Option[(Int, Int)]): List[String] =
    self.toList ++ args.filterNot(a => a.startsWith("--") && launcherOwn(a.drop(2).takeWhile(_ != '='))) ++
      List("--new-window") ++ (if (path.isEmpty) Nil else List("--path=" + path)) ++
      size.map { case (w, h) => "--size=" + w + "x" + h }.toList ++ at.map { case (x, y) => "--position=" + x + "," + y }

  /** `command` started beside this process, its output with this one's: whether it started. */
  private[everyui] def start(command: List[String]): Boolean =
    try {
      val p = new ProcessBuilder(command*).inheritIO().start()
      // waited for, so that one which ends before this does is not left behind
      val reaper = new Thread(() => { p.waitFor(); () }, "everyui-window-reaper")
      reaper.setDaemon(true)
      reaper.start()
      true
    }
    catch { case t: Throwable =>
      everyui.scribe.warn("[windows] a window not opened: " + t)
      false
    }

  /** The key the last window's size and place are kept under, as it closed. */
  private val Placement = "everyui.window"

  /** The size and place a window opens at: `--size=` and `--position=` where given; else the last window's as it
    * closed (its place for the primary alone, as another's is the window manager's to choose); else `size`. A check's
    * run takes neither. */
  private[everyui] def geometry(size: (Double, Double)): ((Double, Double), Option[(Int, Int)]) = {
    val last = if (checking) None else everyui.render.Platform.setting(Placement).split(',').map(_.toIntOption) match {
      case Array(Some(x), Some(y), Some(w), Some(h)) if w > 0 && h > 0 => Some((x, y, w, h))
      case _ => None
    }
    val sized = arg("size").map(_.split('x')).collect { case Array(w, h) => (w.toDoubleOption, h.toDoubleOption) }
      .collect { case (Some(w), Some(h)) => (w, h) }.orElse(last.map(l => (l._3.toDouble, l._4.toDouble))).getOrElse(size)
    val at = arg("position").map(_.split(',').map(_.trim.toIntOption)).collect { case Array(Some(x), Some(y)) => (x, y) }
      .orElse(if (primary()) last.map(l => (l._1, l._2)) else None)
    (sized, at)
  }

  /** Said as a window closes, where it was and its content's size: kept for the next launch. */
  private[everyui] def closed(x: Int, y: Int, width: Int, height: Int): Unit =
    if (!checking && width > 0 && height > 0)
      everyui.render.Platform.saveSetting(Placement, x.toString + "," + y + "," + width + "," + height)

  // calls from the other windows, held until the app's thread is there to run them
  private var later: Option[(() => Unit) => Unit] = None
  private var waiting: Vector[() => Unit] = Vector.empty

  /** `f` on the app's thread, once there is one (`ready`). */
  private[everyui] def deliver(f: () => Unit): Unit = {
    val now = synchronized {
      if (later.isEmpty) waiting = waiting :+ f
      later
    }
    now.foreach(_(f))
  }

  /** The app's thread is up: `later` runs what comes from now on there, and what came before. */
  private[everyui] def ready(run: (() => Unit) => Unit): Unit = {
    val held = synchronized {
      later = Some(run)
      val h = waiting
      waiting = Vector.empty
      h
    }
    held.foreach(run)
  }

  /** The primary chosen, as the launch begins (before its window): false where this launch has handed itself to the
    * running app (`relaunch`), and so is to end. */
  private[everyui] def elect(relaunch: Relaunch): Boolean =
    if (relaunch == Relaunch.Independent || checking) true
    else {
      val handed = relaunch != Relaunch.Separate && !args.exists(a => a.startsWith("--path=") || a == "--new-window")
      val ask = if (!handed) None else Some(if (relaunch == Relaunch.Raise) "raise" else "open")
      DBusConnection.session(deliver).map(b => WindowBus.elect(b, busName, ask)).getOrElse(WindowLock.elect(directory, ask))
    }

  /** What another launch asks of the primary, on the app's thread: a new window (at `path`, "" the app's own start),
    * or its own brought forward, where it is shown: a tray's window, never shown, stays hidden, and nothing is raised
    * (a new window opens apart, and shows nothing of the primary's). Whether it was done. */
  private[window] def asked(what: String, path: String): Boolean = {
    val showing = shown()
    val done = what match {
      case "raise" =>
        if (showing) raise()
        true
      case "open" => (path.isEmpty || valid(path)) && open(path)
      case _ => false
    }
    everyui.scribe.info("[windows] asked to " + what + ", shown " + showing + " before and " + shown() + " after")
    done
  }

  /** This launch is not the primary, as it begins. */
  private[window] def secondary(): Unit = isPrimary @= false

  /** The primary ended, and this one is it now. */
  private[window] def tookOver(): Unit = deliver(() => if (!isPrimary()) {
    everyui.scribe.info("[windows] this window is the primary now")
    isPrimary @= true
  })

  /** The id as a bus's well-known name: `<id>.EveryUI`, each part of it of the letters, digits, `_` and `-` a name
    * may have, none starting with a digit. */
  private[window] def busName: String = {
    val parts = id.split('.').toList.map(_.replaceAll("[^A-Za-z0-9_-]", "_")).filter(_.nonEmpty)
      .map(p => if (p.head.isDigit) "_" + p else p)
    (parts :+ "EveryUI").mkString(".")
  }

  /** The app's own directory for the lock and the socket. */
  private[window] def directory: File = {
    val runtime = Option(System.getenv("XDG_RUNTIME_DIR")).filter(_.nonEmpty).map(new File(_)).filter(_.isDirectory)
    val dir = runtime.map(new File(_, id))
      .getOrElse(new File(System.getProperty("java.io.tmpdir"), id + "-" + System.getProperty("user.name", "user")))
    dir.mkdirs()
    dir
  }
}
