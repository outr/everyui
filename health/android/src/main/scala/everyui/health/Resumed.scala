package everyui.health

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.{Continuation, CoroutineContext, EmptyCoroutineContext}

/** The continuation a Kotlin suspend function is called with from Scala (Suspended): told the function's result as it
  * resumes, a value or the failure Kotlin wraps (`kotlin.Result`'s failure, which `ResultKt.throwOnFailure` throws
  * again), and telling `done` once whichever way it ends. Its context is empty: the client library dispatches its own
  * work (its executors, Binder's threads, Dispatchers where it asks for one) and needs no dispatcher or job from the
  * caller, so the function resumes this on whatever thread finished it. */
final class Resumed[T](done: Either[Throwable, T] => Unit) extends Continuation[T] {
  private val told = new AtomicBoolean(false)

  override def getContext(): CoroutineContext = EmptyCoroutineContext.INSTANCE

  override def resumeWith(result: Any): Unit = {
    val outcome: Either[Throwable, T] =
      try {
        kotlin.ResultKt.throwOnFailure(result.asInstanceOf[AnyRef])
        Right(result.asInstanceOf[T])
      }
      catch { case t: Throwable => Left(t) }
    finish(outcome)
  }

  /** `done` told `outcome`, unless it was told already. */
  def finish(outcome: Either[Throwable, T]): Unit = if (told.compareAndSet(false, true)) done(outcome)
}
