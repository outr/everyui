package everyui.window

import everyui.tray.DBusConnection
import reactify.*

import java.io.File

/** The app's windows on the desktop (the JavaFX and Qt backends): every one in the one process (`everyui.Window`).
  * `Platform.openWindow(path)` opens one at `path` beside the window acting, the size of it and 32 pixels below and to
  * the right of it, its content made by the launch's `run`. The process launched first is the primary: it shows the tray
  * icon (`everyui.tray.Tray`) and notifications, and hears a launch of the app again (`Relaunch`), which it opens as a
  * window of its own, or raises its window for, as the app chose, while the launch ends. Only a launch the app keeps
  * apart (`Relaunch.Separate`) runs beside it as a process of its own, and where the primary ends with one open, that
  * one takes over and shows the tray in its place (`primary`).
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

  /** The launch's own arguments. */
  @volatile private[everyui] var args: Seq[String] = Nil

  /** How a backend opens a window at a path ("" the app's own start) in this process (where it was, and the name it is
    * kept under: `Platform.openWindow`), brings the window acting forward,
    * and says whether any of its windows is shown (a tray's, or one launched with `--headless=1`, never is until the app
    * shows it). */
  @volatile private[everyui] var openAt: (String, Option[everyui.WindowGeometry], String) => Boolean = (_, _, _) => false
  private[everyui] def open(path: String): Boolean = openAt(path, None, "")
  @volatile private[everyui] var raise: () => Unit = () => ()
  @volatile private[everyui] var shown: () => Boolean = () => false
  /** How a backend tells the app what a launch handed over (`Platform.onLaunch`), and whether anything in it hears. */
  @volatile private[everyui] var tell: Map[String, String] => Boolean = _ => false

  /** Whether the app goes on with every window closed: a tray icon keeps it so (`everyui.tray.Tray`), and an app with work
    * of its own to go on with may say so too. Otherwise the last window closed ends it. */
  def keepRunning(on: Boolean): Unit = keeping(on)

  /** Every window open, the first opened first, with the path it shows and where it is (`everyui.Window.geometry`): a
    * session to keep (in a setting, a file) and bring back as the app starts again, each with
    * `Platform.openWindow(path, Some(geometry))` (and the first by `--path=`, `--size=`, `--position=` and
    * `--maximized`). */
  def session: List[(String, Option[everyui.WindowGeometry])] =
    everyui.Window.all.map(w => (w.within(everyui.render.Platform.path()), w.geometry()))
  @volatile private[everyui] var keeping: Boolean => Unit = _ => ()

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
    * running app, and so is to end. A launch for a new window (`--new-window`, the desktop file's New Window) or at a
    * path (`--path=`) asks for a window there, whatever `relaunch` says, but where the app keeps its launches apart
    * (`Relaunch.Separate`); a plain one asks as `relaunch` says.
    *
    * With it goes the token the launcher gave this launch to bring a window forward with (`XDG_ACTIVATION_TOKEN`), and
    * the parameters `--tell=` names (`--tell=data,subject --data=…`), those with a value: the running app hears them
    * (`Platform.onLaunch`), and then opens and raises nothing for the launch by itself. */
  private[everyui] def elect(relaunch: Relaunch): Boolean =
    if (relaunch == Relaunch.Independent || checking) true
    else {
      val path = arg("path").getOrElse("")
      val newWindow = args.contains("--new-window") || path.nonEmpty
      val ask = if (relaunch == Relaunch.Separate) None
        else {
          val token = Option(System.getenv("XDG_ACTIVATION_TOKEN")).filter(Handed.sound).getOrElse("")
          Some(if (relaunch == Relaunch.Raise && !newWindow) Handed("raise", "", token, told)
            else Handed("open", path, token, told))
        }
      DBusConnection.session(deliver).map(b => WindowBus.elect(b, busName, ask)).getOrElse(WindowLock.elect(directory, ask))
    }

  /** The parameters this launch names to be told to the running app (`--tell=data,subject`): each one's value, those with
    * none left out (a desktop file's `--data=%u`, launched from the menu). */
  private[window] def told: Map[String, String] = arg("tell").toList.flatMap(_.split(',')).map(_.trim).filter(_.nonEmpty)
    .flatMap(name => arg(name).filter(_.nonEmpty).map(name -> _)).toMap

  /** How long a launch waits for the running app (its primary) to hear what it hands over, in milliseconds: the primary
    * answers on a thread of its own as soon as it hears it, whatever its own thread is doing, so this is short; where
    * nothing answers in it (a primary hung or gone), the launch goes its own way. */
  private[window] val HandOverWait: Long = 2000L

  /** What another launch asks of the primary, heard on the thread that reads the bus or the socket, before the app's
    * thread does anything with it: whether it is taken (a raise always; a window at a path where the path is one a
    * window opens at, or "" the app's own start), and if so, done later on the app's thread (`asked`), however long
    * that window's content takes to make. The launch that asked ends on a yes. */
  private[window] def heard(h: Handed): Boolean = takes(h) && {
    carry(h)
    true
  }

  /** Whether what another launch asks is taken: a raise always, a window at a path where the path is one a window opens
    * at ("" the app's own start). */
  private[window] def takes(h: Handed): Boolean = h.what match {
    case "raise" => true
    case "open" => h.path.isEmpty || valid(h.path)
    case _ => false
  }

  /** What another launch asked, taken, done on the app's thread (`asked`). */
  private[window] def carry(h: Handed): Unit = deliver(() => asked(h))

  /** As `heard`, for a launch that waits until `until` (this machine's clock, in milliseconds) and goes its own way after:
    * heard too near that, or after it, it is answered no and left undone. */
  private[window] def heardBy(h: Handed, until: Long): Boolean =
    System.currentTimeMillis() < until - HandOverMargin && heard(h)

  // what an answer is given to reach the launch that asked before it stops waiting
  private val HandOverMargin: Long = 250L

  /** What another launch asks of the primary, on the app's thread: a new window (at `path`, "" the app's own start),
    * or the window acting brought forward, where one is shown: a tray's window, never shown, stays hidden, and nothing
    * is raised (a new window opens beside it, and shows nothing of the hidden one). Parameters it was told go to the app
    * instead, where something in it hears them (`tell`): what to show for them, and in which window, is the app's. The
    * launch's token is given to the compositor's next request, before any of it. Whether it was done. */
  private[window] def asked(h: Handed): Boolean = {
    val showing = shown()
    def token(): Unit = if (h.token.nonEmpty) everyui.Window.activation(h.token)
    val telling = h.params.nonEmpty && takes(h) && {
      token()
      tell(h.params)
    }
    val done = telling || (h.what match {
      case "raise" =>
        if (showing) {
          token()
          raise()
        }
        true
      case "open" => (h.path.isEmpty || valid(h.path)) && {
        token()
        open(h.path)
      }
      case _ => false
    })
    everyui.scribe.info("[windows] asked to " + (if (telling) "tell the app of " + h.params.keys.toList.sorted.mkString(", ") else h.what) + ", shown " + showing + " before and " + shown() + " after")
    done
  }

  /** Said where the running app did not answer a hand-off in time (`HandOverWait`), `waited` milliseconds on. */
  private[window] def unanswered(waited: Long): Unit =
    everyui.scribe.info("[windows] the running app did not answer in " + waited + " ms: this launch goes its own way")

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
