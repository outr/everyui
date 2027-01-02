package everyui.task

import everyui.render.Platform

/** A call to come that can be taken back: `Platform.after`, with a way to cancel it.
  *
  * {{{
  *   private var saving: () => Unit = () => ()
  *   field.value.attach { words =>
  *     saving()                                 // the last one, where it has not run, never will
  *     saving = Delayed(0.5, () => save(words))
  *   }
  *   onDispose(() => saving())
  * }}}
  *
  * Cancelled, the call and all it holds are let go at once; the platform's timer, which cannot be stopped everywhere,
  * comes to nothing. Cancelling again, or once it has run, does nothing. Cancel it on the thread it runs on, the one
  * that draws. */
final class Delayed private (private var call: () => Unit) {
  private def run(): Unit = {
    val now = call
    call = null
    if (now != null) now()
  }
  private def cancel(): Unit = call = null
}

object Delayed {
  /** `f` once `seconds` have passed, as `Platform.after` runs it, unless what this returns is called first. */
  def apply(seconds: Double, f: () => Unit): () => Unit = {
    val waiting = new Delayed(f)
    Platform.after(seconds, () => waiting.run())
    () => waiting.cancel()
  }
}
