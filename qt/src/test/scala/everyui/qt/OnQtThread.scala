package everyui.qt

import org.scalatest.{Args, Status, Suite}

/** A suite that drives the layer, run on the one thread the specs drive it from (`OnQtThread.run`): its tests, and its
  * `beforeAll` and `afterAll`. Scala Native's test interface runs each suite on whichever thread of its pool comes, and
  * Qt hears a window's events only on the thread that made its application: a suite run on another drove the window
  * from it, and the window's showing (its expose and focus, posted to the thread that made it) waited unheard, so the
  * specs after it saw no window, about one run in three in some orders. */
trait OnQtThread extends Suite {
  abstract override def run(testName: Option[String], args: Args): Status = OnQtThread.run(super.run(testName, args))
}

object OnQtThread {
  private lazy val thread = java.util.concurrent.Executors.newSingleThreadExecutor { r =>
    val t = new Thread(r, "everyui-qt-spec")
    t.setDaemon(true)
    t
  }
  private val current = new ThreadLocal[Boolean] {
    override def initialValue(): Boolean = false
  }

  /** `f` on the specs' Qt thread, waited for up to `seconds` (a spec stuck on it is not waited out): whether it ran. */
  def within(seconds: Double)(f: => Unit): Boolean = {
    val done = thread.submit(new Runnable {
      def run(): Unit = {
        current.set(true)
        f
      }
    })
    try {
      done.get((seconds * 1000).toLong, java.util.concurrent.TimeUnit.MILLISECONDS)
      true
    } catch {
      case _: Exception => false
    }
  }

  /** `f` on the specs' Qt thread, waited for: its result, or what it threw. */
  def run[T](f: => T): T =
    if (current.get()) f
    else {
      val done = thread.submit(new java.util.concurrent.Callable[T] {
        def call(): T = {
          current.set(true)
          f
        }
      })
      try done.get()
      catch {
        case e: java.util.concurrent.ExecutionException if e.getCause != null => throw e.getCause
      }
    }
}
