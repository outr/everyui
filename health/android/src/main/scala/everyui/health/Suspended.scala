package everyui.health

import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.CoroutineSingletons

/** A Kotlin suspend function called from Scala, as Kotlin compiles one: a method taking a Continuation last, which
  * either answers at once (its value returned) or suspends, returning the COROUTINE_SUSPENDED marker and resuming the
  * continuation later with the value or the failure. `call` hands it a Resumed and tells `done` once either way, a
  * throw before suspending included:
  *
  * {{{
  *   Suspended.call[String](c => client.getChangesToken(request, c)) {
  *     case Right(token) => ...
  *     case Left(t) => ...
  *   }
  * }}}
  *
  * The marker is CoroutineSingletons.COROUTINE_SUSPENDED, the public enum constant
  * `kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED` returns (that accessor lives in a package-private facade part
  * Scala cannot name). */
object Suspended {
  def call[T](start: Continuation[T] => AnyRef)(done: Either[Throwable, T] => Unit): Unit = {
    val resumed = new Resumed[T](done)
    try {
      val answer = start(resumed)
      if (answer ne CoroutineSingletons.COROUTINE_SUSPENDED) resumed.finish(Right(answer.asInstanceOf[T]))
    }
    catch { case t: Throwable => resumed.finish(Left(t)) }
  }
}
