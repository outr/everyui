package everyui.log

/** What EveryUI's network module tells a diagnostic of what it sends and hears (`everyui.debug.Debug`'s network
  * category): each request as it settles, each socket as it opens and closes, and a socket's frames a window at a
  * time. Nothing while `on` is false, at the cost of a test. It is here, beside the log's model, because the network
  * module compiles without the UI layer (a server's build of it), and the two meet here. */
object NetworkTrace {
  /** Whether the network module tells anything. */
  @volatile var on: Boolean = false
  /** Told of each: why (`request`, `socket open`, `socket frames`, ...), about what (the address, its query left
    * off), and its numbers. */
  @volatile var heard: (String, String, List[(String, String)]) => Unit = (_, _, _) => ()
  /** A body or a frame this large, in bytes, or larger is told by itself too, as `large`: its kind, its size, the
    * address, and why it was there. */
  @volatile var largeBytes: Double = 524288.0
  @volatile var large: (String, Double, String, String) => Unit = (_, _, _, _) => ()

  // each socket watched, told to say its window and whether it is to be asked again (one closed is not)
  private var windows: List[() => Boolean] = Nil

  /** A socket's window, to be said at each `report` while it says it is still to be. */
  def watch(window: () => Boolean): Unit = synchronized {
    windows = window :: windows
  }

  /** Each socket watched says its window, and those closed are let go. */
  def report(): Unit = {
    val all = synchronized(windows)
    val kept = all.filter(w => w())
    synchronized {
      windows = windows.filter(w => !all.exists(_ eq w)) ++ kept
    }
  }

  /** Every socket let go: the category turned off. */
  def forget(): Unit = synchronized {
    windows = Nil
  }

  /** `url` without its query or fragment, which may carry a token. */
  def address(url: String): String = {
    val q = url.indexOf('?')
    val h = url.indexOf('#')
    val cut = if (q >= 0 && (h < 0 || q < h)) q else h
    if (cut >= 0) url.substring(0, cut) else url
  }
}
