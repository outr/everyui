package everyui.render

import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.AtomicInteger

/** Something asked on the main thread by a thread of the engine's that cannot go on without the answer
  * (`WebView.stopAt`, of a navigation Android tells only a thread of its own of: PageClient). `post` hands a turn to the
  * main thread. The asker waits `seconds` at most, so a main thread that is itself held up holds the page up and no
  * more: not answered by then, the answer is true, the navigation stopped, and one not yet asked is not asked after.
  * Nothing on the main thread waits for the asker, so neither can hold the other for good. Plain Scala, for the JVM's
  * specs. */
class PageQuestion(post: (() => Unit) => Unit, seconds: Double) {
  // 0 not asked yet, 1 being asked, 2 given up on
  private val state = new AtomicInteger(0)
  private val done = new CountDownLatch(1)
  @volatile private var answer = true

  /** What `ask` says on the main thread, true where it does not say in time or throws. */
  def answered(ask: () => Boolean): Boolean = {
    post(() => if (state.compareAndSet(0, 1)) try answer = ask() finally done.countDown())
    val said =
      try done.await((seconds * 1000.0).toLong, TimeUnit.MILLISECONDS)
      catch { case _: InterruptedException => false }
    if (!said) state.compareAndSet(0, 2)
    if (said) answer else true
  }
}
