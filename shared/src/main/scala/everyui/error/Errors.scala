package everyui.error

import everyui.render.Platform

/** Every error in the app, told to whatever listens (`onProblem`): what nothing caught, as the platform hears it
  * (`Platform.onUncaught`: the window's `error` and `unhandledrejection` on the web, a thread's uncaught exception on
  * the desktop and Android, a Roku's own report of a handler's throw), and what EveryUI catches where it calls the
  * app's code, with where that was: an event on a component (a click, a key, the pointer), and a frame (a task, an
  * animation). A listener's change of a value whose listeners throw is caught where EveryUI set it off, so a binding
  * that throws on a click is that click's. A rapid Task of the app's own is told with `everyui.network.Reported`.
  *
  * Until something listens nothing is caught that was not before: an event's throw goes where it went (the platform's
  * console, Android's crash). Once one does, an event that throws is told and the app goes on, as a web page does.
  * A listener that throws is not told of it, and a problem met while telling one is not told again.
  *
  * A callback the platform runs for the app on a turn of its own (`Platform.later`, `after`, `offThread` and so
  * `Task.off`) is caught whether anything listens or not, and told to `onCallbackThrow` with its throwable (0.1.94).
  *
  * {{{
  *   Errors.onProblem(p => myLog.error(p.where + ": " + p.message, p.stack))
  * }}} */
object Errors {
  @volatile private var listeners: List[Problem => Unit] = Nil
  @volatile private var hearing = false
  @volatile private var telling = false

  /** `f` told every problem from now on; returns what stops it. */
  def onProblem(f: Problem => Unit): () => Unit = {
    if (!hearing) {
      hearing = true
      Platform.onUncaught((message, stack) => tell(Problem("uncaught", message, stack)))
    }
    listeners = listeners :+ f
    () => listeners = listeners.filterNot(_ eq f)
  }

  /** Whether anything listens. */
  def listening: Boolean = listeners.nonEmpty

  /** `t`, thrown `where`, told: to the platform's log, and to what listens. */
  def report(where: String, t: Throwable): Unit = {
    Platform.logError(where, t)
    tell(Problem(where, t.toString, Platform.stackOf(t)))
  }

  /** A problem with no throwable, told as it is. */
  def report(where: String, message: String, stack: String = ""): Unit = tell(Problem(where, message, stack))

  @volatile private var callbackHooks: List[(String, Throwable) => Unit] = Nil

  /** `f` told every throw out of a callback the platform runs for the app on a turn of its own, from now on, with where
    * it was ("Platform.later", "Platform.after", or "Platform.offThread", which runs `Task.off`'s work) and the
    * throwable itself: on every platform such a throw is caught where it is run, logged and told (here, and to
    * `onProblem` as `where`'s), and the app goes on, where on Android it was the app's crash. An `OutOfMemoryError`
    * and a `StackOverflowError` are caught as well, the allocation or the calls that failed being let go as the throw
    * unwinds them; only the JVM's own breakdowns (`InternalError`, `UnknownError`) go on as they went. A hook that
    * throws is not told of it. Returns what stops it. CONSUMING.md, "Errors". (0.1.94)
    *
    * {{{
    *   Errors.onCallbackThrow((where, t) => if (t.isInstanceOf[OutOfMemoryError]) dropCaches() else log(where, t))
    * }}} */
  def onCallbackThrow(f: (String, Throwable) => Unit): () => Unit = {
    callbackHooks = callbackHooks :+ f
    () => callbackHooks = callbackHooks.filterNot(_ eq f)
  }

  /** A throw out of a callback the platform ran (`onCallbackThrow`), caught there: logged, and told to what listens.
    * Nothing it meets while telling (another `OutOfMemoryError`, say) goes further. */
  private[everyui] def callbackThrew(where: String, t: Throwable): Unit = {
    try report(where, t) catch { case _: Throwable => () }
    callbackHooks.foreach(f => try f(where, t) catch { case _: Throwable => () })
  }

  /** `f`, a callback run for the app on a turn of its own (`onCallbackThrow`), as a backend with no JVM runs it: any
    * throw out of it caught and told as `where`'s. */
  private[everyui] def callback(where: String, f: () => Unit): Unit =
    try f() catch { case t: Throwable => callbackThrew(where, t) }

  /** `f`, run where EveryUI calls the app's code: a throw from it told as `where`'s, `otherwise` in its place, once
    * something listens; before that it is thrown on as it was. */
  def guard[T](where: => String, otherwise: => T)(f: => T): T =
    if (listeners.isEmpty) f
    else try f catch {
      case t: Throwable =>
        report(where, t)
        otherwise
    }

  private def tell(problem: Problem): Unit = if (!telling) {
    telling = true
    try listeners.foreach(f => try f(problem) catch { case _: Throwable => () })
    finally telling = false
  }
}
