package everyui.qt

import java.io.File
import java.nio.file.Files

/** The app's windows brought back under names of its own (`everyui.Window.name`) where the compositor keeps them:
  * Wayland's session management (xdg_session_manager_v1), which the layer finds in the Qt it runs on (everyui_qt.cpp:
  * "a window the compositor brings back under a name"). The compositor keeps each named window's place, size, state and
  * output in a session of the app's, and gives the session an id; the id is kept here, in the app's config directory
  * (`window-session`, a line for each desktop, `XDG_CURRENT_DESKTOP`, as the protocol has a client keep one for each),
  * and handed to Qt as the app next starts, so a window named as before is put back as it was before its first frame.
  * An app that names no window has no file, and Qt starts as it always has. Elsewhere (X11, macOS, Windows, a compositor
  * without the protocol) the calls do nothing, and the window is placed as its geometry says (`eui_window_restore`). */
private[qt] object WindowSession {
  private def file: File = new File(Settings.directory("config"), "window-session")
  private def desktop: String = Option(System.getenv("XDG_CURRENT_DESKTOP")).map(_.trim).filter(_.nonEmpty)
    .getOrElse("-").replaceAll("\\s+", "-")

  // each desktop's session id, as the file has them
  private def kept: Map[String, String] =
    try {
      if (!file.isFile) Map.empty
      else new String(Files.readAllBytes(file.toPath), "UTF-8").linesIterator.map(_.split(' ')).collect {
        case Array(d, id) if d.nonEmpty && id.nonEmpty => d -> id
      }.toMap
    } catch { case _: Throwable => Map.empty }

  private def keep(id: String): Unit = {
    val now = if (id.isEmpty) kept - desktop else kept + (desktop -> id)
    if (now != kept)
      try Files.write(file.toPath, now.map((d, i) => d + " " + i + "\n").mkString.getBytes("UTF-8"))
      catch { case _: Throwable => () }
  }

  /** Before the layer starts: the session this desktop's compositor kept the app's windows in, to resume. */
  def resume(): Unit = kept.get(desktop).foreach(Abi.eui_window_session)

  /** `w` named `name` before it is first shown: its toplevel restored under it where the compositor keeps a session, and
    * the session's id kept for the next run (a new one where the compositor made the session afresh). */
  def named(w: QtWindow, name: String): Unit = if (name.nonEmpty && w.root != 0L) {
    w.window.named = name
    if (Abi.eui_window_name(w.root, name) == 1) {
      val id = Abi.eui_window_session_id()
      if (id.nonEmpty && !kept.get(desktop).contains(id)) keep(id)
    }
  }

  /** What the compositor kept of `name` forgotten. */
  def forget(name: String): Unit = if (name.nonEmpty) Abi.eui_window_forget(name)
}
