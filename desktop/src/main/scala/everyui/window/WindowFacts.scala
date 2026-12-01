package everyui.window

import everyui.app.PathHistory

/** What the desktop's backends (JavaFX, Qt) keep of each window of the app (`everyui.Window`), as a browser keeps each
  * of its windows': its path and its history of paths (`Platform.path`, `onPath`, `canGoBack`, `back()`), the values
  * kept for it alone as long as it is open (`Platform.windowSetting`), whether it has the system's focus, and who hears
  * it go away, come back, gain or lose the focus and close. `Platform`'s calls are the window acting's
  * (`everyui.Window.current`). */
final class WindowFacts(start: String) {
  /** The path it shows: `--path=`, or the path it was opened at, then whatever the app pushes. */
  var path: String = start
  private[everyui] var history: PathHistory = null

  /** Its history of paths, made as it is first wanted, from the path it shows then. */
  def paths: PathHistory = {
    if (history == null) history = new PathHistory(path)
    history
  }

  /** The values kept for it alone (`Platform.windowSetting`), as long as it is open. */
  var settings: Map[String, String] = Map.empty

  private var focus: Boolean = true
  private var resumers: List[() => Unit] = Nil
  private var aways: List[() => Unit] = Nil
  private var focusers: List[() => Unit] = Nil
  private var blurrers: List[() => Unit] = Nil
  private var closers: List[() => Unit] = Nil

  /** A step back or forward through its paths (`path` moved and the app told), where there was one. */
  def arrive(step: Option[String]): Boolean = step match {
    case Some(to) =>
      path = to
      paths.tell(to)
      true
    case None => false
  }

  def onResume(f: () => Unit): () => Unit = {
    resumers = resumers :+ f
    () => resumers = resumers.filterNot(_ eq f)
  }
  def resumed(): Unit = resumers.foreach(f => f())

  def onAway(f: () => Unit): () => Unit = {
    aways = aways :+ f
    () => aways = aways.filterNot(_ eq f)
  }
  def away(): Unit = aways.foreach(f => f())

  def onFocus(f: () => Unit): () => Unit = {
    focusers = focusers :+ f
    () => focusers = focusers.filterNot(_ eq f)
  }
  def onBlur(f: () => Unit): () => Unit = {
    blurrers = blurrers :+ f
    () => blurrers = blurrers.filterNot(_ eq f)
  }
  /** Whether it has the system's focus, as last told. */
  def focused: Boolean = focus
  /** Told as it gets the focus (`has`) or loses it: heard once each way. */
  def focusNow(has: Boolean): Unit = if (has != focus) {
    focus = has
    (if (has) focusers else blurrers).foreach(f => f())
  }

  def onClose(f: () => Unit): () => Unit = {
    closers = closers :+ f
    () => closers = closers.filterNot(_ eq f)
  }
  /** Closed for good: what heard it told, once. */
  def closing(): Unit = {
    val told = closers
    closers = Nil
    told.foreach(f => f())
  }
}
