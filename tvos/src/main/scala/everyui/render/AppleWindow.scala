package everyui.render

import everyui.Window
import everyui.app.Presence
import everyui.tvos.*

/** One of the app's windows on an Apple device, beside its `everyui.Window` (`Window.platform`): what the Swift runtime
  * knows it by (`id`: Pane, swift/runtime/WindowsRuntime.swift), its path and its values, and who hears it go away, come
  * back, gain or lose the focus and close. `Platform`'s calls are the window acting's (`AppleWindow.current`).
  *
  * An app has the one, but on an iPad whose build asks for several (`AppleApp.windows`), where each is a scene of UIKit's
  * and the runtime tells of them by one hook (`AppleWindow.heard`). */
final class AppleWindow(val window: Window, val id: Int, start: String) {
  private var at: String = start
  /** The values kept for it alone (`Platform.windowSetting`), as long as it is open. */
  var settings: Map[String, String] = Map.empty

  /** The path it shows. iPadOS is told too, as it is what the window comes back by. */
  def path: String = at
  def goTo(path: String): Unit = {
    at = path
    if (AppleWindow.several) uiWindowPath(id, path)
  }

  private var resumers: List[() => Unit] = Nil
  private var aways: List[() => Unit] = Nil
  private var focusers: List[() => Unit] = Nil
  private var blurrers: List[() => Unit] = Nil
  private var closers: List[() => Unit] = Nil

  // resigning active or going into the background is away, and active again is back: once each, heard from the first that
  // asks where the app has one window, and by the runtime's hook where it has several
  private val presence = new Presence(() => away(), () => resumed())
  private var listening = false
  private def listen(): Unit = if (!listening && !AppleWindow.several) {
    listening = true
    uiOnLifecycle(() => presence.shown(), () => presence.hidden())
  }

  def onResume(f: () => Unit): () => Unit = {
    listen()
    resumers = resumers :+ f
    () => resumers = resumers.filterNot(_ eq f)
  }
  /** Back: a frame first, so what moved on while it was away is drawn. */
  def resumed(): Unit = {
    everyui.task.Frames.resumed()
    resumers.foreach(f => f())
  }

  def onAway(f: () => Unit): () => Unit = {
    listen()
    aways = aways :+ f
    () => aways = aways.filterNot(_ eq f)
  }
  def away(): Unit = aways.foreach(f => f())

  def shown(): Unit = presence.shown()
  def hidden(): Unit = presence.hidden()

  // the focus, of several windows: the one last used, while it is in front. Of one, whether the app is in front
  private var focus: Boolean = id == 1

  def focused(): Boolean =
    if (AppleWindow.several) focus
    else {
      listen()
      !presence.isAway
    }
  def onFocus(f: () => Unit): () => Unit =
    if (!AppleWindow.several) onResume(f)
    else {
      focusers = focusers :+ f
      () => focusers = focusers.filterNot(_ eq f)
    }
  def onBlur(f: () => Unit): () => Unit =
    if (!AppleWindow.several) onAway(f)
    else {
      blurrers = blurrers :+ f
      () => blurrers = blurrers.filterNot(_ eq f)
    }
  def focusNow(has: Boolean): Unit = if (has != focus) {
    focus = has
    if (has) focusers.foreach(f => f()) else blurrers.foreach(f => f())
  }

  def onClose(f: () => Unit): () => Unit = {
    closers = closers :+ f
    () => closers = closers.filterNot(_ eq f)
  }
  /** Closed for good, or the app ending: what heard it told, once. */
  def closing(): Unit = {
    val told = closers
    closers = Nil
    told.foreach(f => f())
  }
}

object AppleWindow {
  private var started = false
  /** Whether the app's windows are scenes, of which it may open several (an iPad's, where its build asks for them). */
  var several: Boolean = false

  /** The app's windows followed, where it may have several: from before its first is made, so that each reaction keeps the
    * window that attached it. */
  def start(): Boolean = {
    if (!started) {
      started = true
      if (uiWindowed()) {
        several = true
        Window.reactionsInWindows(true)
        Window.onActing(w => if (w.platform != null) uiWindowActs(of(w).id))
        uiOnWindows((what: String, id: Int, path: String, name: String) => heard(what, id, path, name))
      }
    }
    several
  }

  /** `w`'s, made as it is first wanted: the first window's. Every other has its own from its making (`opened`). */
  def of(w: Window): AppleWindow = {
    if (w.platform == null) {
      w.platform = new AppleWindow(w, 1, "")
      if (several) called(w, 1, uiWindowName(1))
    }
    w.platform.asInstanceOf[AppleWindow]
  }

  /** The window acting's. */
  def current: AppleWindow = of(Window.current)

  // its name, and how it is closed, brought forward and forgotten, by iPadOS
  private def called(w: Window, id: Int, name: String): Unit = {
    w.named = name
    w.closer = () => uiWindowClose(id)
    w.raiser = () => uiWindowRaise(id)
    w.forgetter = () => uiWindowForget(id)
  }

  private def find(id: Int): Option[AppleWindow] =
    Window.all.filter(_.platform != null).map(w => of(w)).find(_.id == id)

  private def heard(what: String, id: Int, path: String, name: String): Unit =
    if (what == "opened") opened(id, path, name)
    else find(id).foreach { a =>
      if (what == "acts") Window.act(a.window)
      else if (what == "focus") a.focusNow(true)
      else if (what == "blur") a.focusNow(false)
      else if (what == "shown") a.shown()
      else if (what == "hidden") a.hidden()
      else if (what == "named") called(a.window, id, name)
      else if (what == "closed") {
        a.window.within(a.closing())
        Window.closed(a.window)
      }
    }

  /** A window of iPadOS's is there for its content (asked for by `Platform.openWindow` or by the person, or brought back):
    * made by what the app gave `Window.each`, else by its `main` again, with it acting at its path. Where that throws, the
    * window says so, as `Window.onRunFailed` has it. */
  private def opened(id: Int, path: String, name: String): Unit = {
    val w = Window.make()
    w.platform = new AppleWindow(w, id, path)
    called(w, id, name)
    uiWindowActs(id)
    try w.within {
      w.root
      Window.content match {
        case Some(run) => run()
        case None => uiWindowMain()
      }
    }
    catch { case t: Throwable => Window.runFailed(w, t) }
  }

  /** `f` told in the window acting now, whatever acts as it comes: what is asked for and answered later. `f` itself where
    * the app has one window. */
  def here(f: () => Unit): () => Unit =
    if (!several) f
    else {
      val in = Window.asked
      if (in == null) f else () => if (in.isOpen) in.within(f()) else f()
    }
}
