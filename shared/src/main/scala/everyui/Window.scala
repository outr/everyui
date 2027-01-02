package everyui

import everyui.render.Platform
import reactify.*

/** A window of the app, and what is its own: its components (`root`, which `ui` is while it acts), its focus
  * (`everyui.focus.Focus`, the Focus guard among it), its screens (`ScreenManager.running`), its dialogs, menus, toasts
  * and tips, its paths and Back (`Platform.path`, `onPath`, `canGoBack`, `back()`), its size, its screen's pixels, its
  * focus among the system's windows and its being away (`Platform.onAway`: what is in it rests, `Activity`), and the
  * values kept for it alone (`Platform.windowSetting`). Everything else is the app's, once for all its windows: its
  * services and its singletons, its settings, its theme and its size (`UiScale`).
  *
  * The desktop (Qt, both editions, and JavaFX) opens as many as the app asks for in one process (`Platform.openWindow`,
  * a launch handed to the running app), and so does an iPad whose app's build asks for them (`AppleApp.windows`); every
  * other platform has the one. What acts is `Window.current`: the window an
  * event came to (a key, a press, its resizing), a timer or a call made later in it, or the one being opened while its
  * content is made; a component's own is `Component.window`. */
final class Window private[everyui] (val number: Int) {
  private var made: WindowRoot = null
  private var closedYet = false

  /** The backend's own of this window: its node, its scene, what the system says of it. */
  private[everyui] var platform: AnyRef = null

  /** The top of what is in it: what `ui` is while it acts. */
  def root: WindowRoot = {
    if (made == null) made = within(new WindowRoot(this))
    made
  }

  /** Whether its root has been made (a window whose content is not made yet has nothing to take apart). */
  private[everyui] def rooted: Boolean = made != null

  /** Whether it is open: closed for good once its close went through (`Window.closed`). */
  def isOpen: Boolean = !closedYet

  /** `f` with this window acting (`Window.current`), then the one acting before. */
  def within[T](f: => T): T = Window.within(this)(f)

  /** Its focus, the keys' way through what is in it (`everyui.focus.Focus` for the window acting). */
  private[everyui] lazy val focus: everyui.focus.WindowFocus = new everyui.focus.WindowFocus(this)
  /** The screens it shows (`ScreenManager.running`, as it is the window's). */
  private[everyui] var screens: Option[everyui.app.screen.ScreenManager] = None
  /** Its dialogs, its toast, its tip and its coach marks. */
  private[everyui] lazy val modals: everyui.component.ModalStack = new everyui.component.ModalStack(this)
  private[everyui] lazy val toasts: everyui.kit.ToastSlot = new everyui.kit.ToastSlot
  private[everyui] lazy val tips: everyui.tooltip.TipSlot = new everyui.tooltip.TipSlot
  /** The showing screen's shortcuts (`Keymap.shown`), and those put over them while a dialog is up (`Keymap.layers`). */
  private[everyui] lazy val keymapShown: Var[() => Option[everyui.keymap.Keymap]] = Var(() => None)
  private[everyui] lazy val keymapLayers: Var[List[everyui.keymap.Keymap]] = Var(Nil)
  /** What asks before it closes (`Platform.leaveGuard`). */
  private[everyui] lazy val guards: everyui.app.WindowGuards = new everyui.app.WindowGuards

  private var focusHeard: Var[Boolean] = null
  private var awayHeard: Var[Boolean] = null

  /** Whether it has the system's focus: the window in front, typed into. */
  def focused: Val[Boolean] = {
    if (focusHeard == null) {
      focusHeard = Var(within(Platform.windowFocused()))
      within {
        Platform.onFocus(() => focusHeard @= true)
        Platform.onBlur(() => focusHeard @= false)
      }
    }
    focusHeard
  }

  /** Whether it is away: minimised, the page hidden, another app in front. What is in it rests meanwhile. */
  def away: Val[Boolean] = {
    if (awayHeard == null) {
      awayHeard = Var(false)
      within {
        Platform.onAway(() => awayHeard @= true)
        Platform.onResume(() => awayHeard @= false)
      }
    }
    awayHeard
  }

  private[everyui] lazy val placed: Var[Option[WindowGeometry]] = Var(None)
  /** Where it is and how large, maximised or not, and on which screen, as it moves, resizes, is maximised or changes
    * screen (`WindowGeometry`, logical pixels): the desktop's windows (Qt, JavaFX); None on every other platform. With
    * `Platform.path` read in each window (`w.within(Platform.path())`), a session to bring back later
    * (`Platform.openWindow(path, Some(geometry))`). */
  def geometry: Val[Option[WindowGeometry]] = placed

  private[everyui] var named: String = ""
  /** The name the system keeps where it is under between runs, as the app gave it (`Platform.openWindow`'s `name`, the
    * first window's `--window-name=`): "" for none. Opened again under it in a later run, the window comes back where
    * the system kept it, on its screen, its size and maximised or not, where the system does so (Wayland's session
    * management: CONSUMING.md, "Windows brought back under a name"). */
  def name: String = named

  /** What the system kept of where it was under its `name` forgotten: opened again under it, it starts afresh. A named
    * window closed for good while another of the app's stays open is forgotten so already; quitting forgets none. */
  def forget(): Unit = if (named.nonEmpty) forgetter()
  private[everyui] var forgetter: () => Unit = () => ()

  /** How many of the screen's pixels each of its own is: the screen it is on, times the size the app is drawn at. */
  def pixelRatio: Double = within(Platform.pixelRatio())

  /** Closed, as its own close button closes it (what guards it is asked first: `Platform.leaveGuard`). The last
    * window closed ends the app unless something keeps it (a tray icon). */
  def close(): Unit = if (isOpen) closer()
  /** Brought to the front, shown where it was hidden. On Wayland a compositor lets an app raise its window only with a
    * token of the press or the launch that asked for it: `token` is one the app was given through a channel of its own
    * (`XDG_ACTIVATION_TOKEN` in the environment of a launch that told it something). A launch handed to the running app,
    * a notification's click and a choice in the tray, bring theirs by themselves, and the next `raise()` uses it. Without one KWin and Mutter
    * may only mark the window in the task bar. Elsewhere it means nothing. */
  def raise(token: String = ""): Unit = if (isOpen) {
    val leave = if (token.nonEmpty) token else Window.offered()
    if (leave.nonEmpty) Window.activation(leave)
    raiser()
  }

  private[everyui] var closer: () => Unit = () => Platform.quit()
  private[everyui] var raiser: () => Unit = () => ()

  private var closers: List[() => Unit] = Nil
  /** `f` as it closes, for good: what is in it is taken apart after. Returns what stops it being told. */
  def onClose(f: () => Unit): () => Unit = {
    closers = closers :+ f
    () => closers = closers.filterNot(_ eq f)
  }

  private[everyui] def closing(): Unit = {
    val told = closers
    closers = Nil
    told.foreach(f => f())
  }

  override def toString: String = "Window " + number.toString
}

object Window {
  /** How a backend gives the compositor a token for the next window it asks to bring forward (Qt on Wayland). */
  @volatile private[everyui] var activation: String => Unit = _ => ()
  /** The token of a choice in the tray, taken as it is asked for (`TrayToken`); "" where there is none. */
  @volatile private[everyui] var offered: () => String = () => ""

  private var opened: List[Window] = Nil
  private var acting: Window = null
  private var numbered = 0
  private var begun = false

  // what the platform hears of each window that acts after another, where it keeps the one acting too (`onActing`)
  private var actingHeard: Window => Unit = (_: Window) => ()
  private var hearsActing = false

  /** `f` told each window that acts from now on in place of another, before anything is done in it: for a platform whose own
    * calls are the window acting's and which keeps that itself (an iPad's Swift runtime). */
  private[everyui] def onActing(f: Window => Unit): Unit = {
    actingHeard = f
    hearsActing = true
  }

  private def turnTo(w: Window): Unit = if (!(acting eq w)) {
    acting = w
    if (hearsActing) actingHeard(w)
  }

  private var contents: Option[() => Unit] = None

  /** What each of the app's windows holds: `run` made in the window acting now, and in each the platform opens after it,
    * with that one acting. Called in the app's `main`, in place of making the first window's content there, once what the
    * app does once (its services, its settings) is done. An iPad's windows are made so (`AppleApp.windows`); where the
    * launcher takes each window's `run` itself (the desktop's), and where there is one window, this is `run` and no more.
    *
    * {{{
    *   @main def main(): Unit = {
    *     Server.connect()
    *     Window.each(() => new Screens().run())
    *   }
    * }}} */
  def each(run: () => Unit): Unit = {
    contents = Some(run)
    run()
  }

  /** What `each` was given, None where the app said nothing of its windows. */
  private[everyui] def content: Option[() => Unit] = contents

  // whether the app may have several windows at once (the desktop's launchers say so: `reactionsInWindows`)
  @volatile private var several = false
  // the window a reaction attached in it runs in, on a thread other than the drawing thread (a socket's, a timer's):
  // that thread's alone, the drawing thread's being `acting`
  private lazy val offThread: ThreadLocal[Window] = new ThreadLocal[Window]

  /** From now on, a reaction attached while a window acts (`attach`, `changes`, `on`, `once` on any `Var`, `Val`,
    * `Channel` or `Stored`), and a value first worked out while one does, runs with that window as `Window.current`,
    * whoever fires it: a change made in another window, a socket's thread, a timer (`WindowReactions`, reactify's
    * `ReactionContext`). The desktop's launchers say so, as their windows share the app's values, and an iPad's app of
    * several windows; where the app has one window (everywhere else) it is always the one acting, nothing is captured,
    * and nothing is made. Reactions
    * attached before keep what they had. */
  private[everyui] def reactionsInWindows(on: Boolean): Unit = {
    several = on
    reactify.ReactionContext.install(if (on) WindowReactions else null)
  }

  /** The window a reaction attached now keeps (`WindowReactions.capture`): the one acting, without one made where none
    * is yet (null: nothing kept). */
  private[everyui] def capturing: Window = asked

  // what `entered` gives back where it changed nothing, and where no window acted before
  private val Kept: AnyRef = new WindowMarker
  private val NoneActing: AnyRef = new WindowMarker

  /** `w` made the window acting as a reaction attached in it runs (`WindowReactions.enter`): on the drawing thread the
    * window acting, as `within` makes it; on another, that thread's own. What was before, for `left`. A window closed
    * since is not made to act. */
  private[everyui] def entered(w: Window): AnyRef =
    if (!w.isOpen) Kept
    else if (Platform.onDrawingThread()) {
      val was = acting
      turnTo(w)
      if (was == null) NoneActing else was
    }
    else {
      val was = offThread.get()
      offThread.set(w)
      if (was == null) NoneActing else was
    }

  /** What `entered` gave back made current again, as the reaction ends: the window acting before (where it is still
    * open, as `within` leaves it), or this thread's own. */
  private[everyui] def left(before: AnyRef): Unit =
    if (before eq Kept) ()
    else if (Platform.onDrawingThread()) {
      if (!(before eq NoneActing)) {
        val was = before.asInstanceOf[Window]
        if (was.isOpen) turnTo(was)
      }
    }
    else offThread.set(if (before eq NoneActing) null else before.asInstanceOf[Window])

  /** The window acting: the one an event came to, a timer or a later call was made in, or one being opened while its
    * content is made; else the one that last did. The first is made as it is first asked for, as `ui` was. Off the
    * drawing thread, while a reaction attached in a window runs there (`reactionsInWindows`), that window. */
  def current: Window = {
    val reacting = if (several) offThread.get() else null
    if (reacting != null) reacting
    else {
      if (acting == null) acting = make()
      acting
    }
  }

  /** Every window open, the first opened first. */
  def all: List[Window] = opened

  /** Whether more than one is open: what is told later is told in the window it was asked in. */
  def many: Boolean = opened.nonEmpty && opened.tail.nonEmpty

  /** The window acting, none (null) before the first is made: what a call made later is told in. */
  private[everyui] def asked: Window = {
    val reacting = if (several) offThread.get() else null
    if (reacting != null) reacting else acting
  }

  /** `f` with `w` acting, then the one acting before it (where that is still open). */
  def within[T](w: Window)(f: => T): T = {
    val was = acting
    turnTo(w)
    try f
    finally if (was != null && was.isOpen) turnTo(was)
  }

  /** A new window, acting from now on (a backend's, as it opens one). */
  private[everyui] def make(): Window = {
    numbered += 1
    val w = new Window(numbered)
    opened = opened :+ w
    turnTo(w)
    w
  }

  private var failedHeard: (Window, Throwable) => Unit = (w, t) => showRunFailed(w, t)

  /** `f` told, in place of what EveryUI shows, of a window whose content threw as it was made: the launch's `run` for a
    * window `Platform.openWindow`, the desktop file's New Window or a launch handed to the running app opened (the
    * desktop's windows). The window is open and shown, the error reported (`everyui.error.Errors`), and `f` runs with it
    * acting: it may close it (`close()`), put content of its own in it, or show what EveryUI does (`showRunFailed`). A
    * launch handed over has ended by then either way: the window is the running app's to decide on. */
  def onRunFailed(f: (Window, Throwable) => Unit): Unit = failedHeard = f

  /** What a window whose content threw shows by default: what was made of it taken away, then that it could not open,
    * the error's message, and Close. */
  def showRunFailed(w: Window, t: Throwable): Unit = WindowFailed.show(w, t)

  /** `w`'s content threw as it was made (`t`): reported, then `onRunFailed`'s, with `w` acting (what EveryUI shows where
    * that throws too). */
  private[everyui] def runFailed(w: Window, t: Throwable): Unit = within(w) {
    everyui.error.Errors.report("window " + w.number.toString + " run", t)
    if (w.isOpen) {
      try failedHeard(w, t)
      catch {
        case e: Throwable =>
          everyui.error.Errors.report("Window.onRunFailed", e)
          if (w.isOpen) showRunFailed(w, t)
      }
    }
  }

  /** An event of `w`'s is being heard: it acts from now on. */
  private[everyui] def act(w: Window): Unit = if (w != null && w.isOpen) turnTo(w)

  /** `w` closed for good: told (`onClose`), what is in it taken apart, and another acting where it was. */
  private[everyui] def closed(w: Window): Unit = if (w.isOpen) {
    within(w) {
      w.closing()
      w.screens.foreach(everyui.app.screen.ScreenManager.left)
      w.screens = None
      if (w.rooted) w.root.dispose()
    }
    w.closedYet = true
    opened = opened.filterNot(_ eq w)
    if ((acting eq w) && opened.nonEmpty) turnTo(opened.last)
    everyui.app.AppFront.closed(w)
  }

  // what is the app's once, made with its first window's root
  private[everyui] def started(): Unit = if (!begun) {
    begun = true
    // a size chosen outside the range is taken into it (set again, which comes back here)
    everyui.theme.UiScale.factor.attach(f => if (everyui.theme.UiScale.chosen() != f) everyui.theme.UiScale.factor @= everyui.theme.UiScale.chosen())
    everyui.focus.Focus.listen()
  }
}
