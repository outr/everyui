package everyui.monaco

import everyui.render.Platform

/** Whether Monaco still wants what it asked a provider for: cancelled once it has stopped waiting (the user typed on,
  * moved away, closed the list), on every platform as Monaco's own token is. A provider that takes long (a language
  * server's request) stops early `onCancel`; what it answers after is let go of. */
class MonacoCancellationToken {
  private var cancelled = false
  private var listeners: List[() => Unit] = Nil

  def isCancellationRequested: Boolean = cancelled

  /** `f` run as Monaco cancels, or at once if it has. */
  def onCancel(f: => Unit): Unit = if (cancelled) f else listeners = listeners :+ (() => f)

  private[monaco] def cancel(): Unit = if (!cancelled) {
    cancelled = true
    val now = listeners
    listeners = Nil
    now.foreach(l => try l() catch {
      case t: Throwable => Platform.log("[monaco] a cancellation listener failed: " + t.getMessage)
    })
  }
}

object MonacoCancellationToken {
  /** A token nothing cancels: what a request no one can cancel carries. */
  def never: MonacoCancellationToken = new MonacoCancellationToken
}
