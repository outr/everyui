package everyui.activity

import android.content.Context
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/** A service retains the app runtime independently of an activity. Retentions must be closed in service teardown. */
object ServiceRuntime {
  @volatile private var application: Context = null
  private val retained = new AtomicInteger()
  /** The runtime started with the application `context` is of, and its memory pressure heard from then on
    * (`everyui.render.MemoryTrim`: an activity's process, a service's, a widget's); and the files that processes of the
    * app's that were killed left in its cache cleared, off this thread. */
  def init(context: Context): Unit = {
    application = context.getApplicationContext
    everyui.render.MemoryTrim.watch(application)
    everyui.render.FileAccess.clearLeftovers()
  }
  def context: Context = Option(application).getOrElse(throw new IllegalStateException("Application runtime is not initialized."))
  def active: Boolean = retained.get() > 0
  def retain(context: Context): AutoCloseable = {
    init(context)
    retained.incrementAndGet()
    new AutoCloseable {
      private val closed = new AtomicBoolean(false)
      def close(): Unit = if (closed.compareAndSet(false, true)) { retained.decrementAndGet(); () }
    }
  }
}
