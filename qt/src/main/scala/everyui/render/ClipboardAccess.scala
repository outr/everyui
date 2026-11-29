package everyui.render

import everyui.qt.{Abi, Host}

/** The clipboard read (`everyui.clipboard.Clipboard`) from Qt's (the system's, Wayland's or X11's), at once: its text,
  * or None where it holds none. */
object ClipboardAccess {
  def readable(): Boolean = Platform.clipboard()

  def read(done: Option[String] => Unit): Unit =
    done(if (!readable()) None else Some(Host.taken(Abi.eui_clipboard_get())).filter(_.nonEmpty))
}
