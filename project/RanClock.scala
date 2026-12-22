import java.io.File

/** A clock for the build's own checks that counts the time processes were given to run, not the clock's, as the Qt
  * specs' waits do (everyui.qt.Progress): a spell of the clock counts as much of it as their threads ran of what they
  * wanted to run, from /proc/<pid>/task/<tid>/schedstat (the time each ran, and the time it waited, runnable, for a CPU).
  * Idle or busy on an idle machine every second counts; on one starved by another project's build a tenth may. Roku's
  * demos ran 40 s by the clock in brs-engine and `seam` was stopped short of its last probe at a load of three times the
  * cores. Without /proc (macOS, Windows) the clock counts as it goes. `cap` times the seconds by the clock end it
  * whatever it counted. */
final class RanClock(pids: () => Seq[Long]) {
  private val began = System.nanoTime()
  private var last = began
  private var counted = 0.0
  private var before: Map[Long, (Long, Long)] = RanClock.threads(pids())

  /** Seconds counted so far; call it every so often (each call counts the spell since the last). */
  def seconds(): Double = {
    val now = System.nanoTime()
    val after = RanClock.threads(pids())
    var ran = 0L
    var waited = 0L
    after.foreach { case (t, (r, w)) =>
      before.get(t).foreach { case (r0, w0) =>
        ran += math.max(0L, r - r0)
        waited += math.max(0L, w - w0)
      }
    }
    before = after
    val share = if (ran + waited <= 0L) 1.0 else ran.toDouble / (ran + waited).toDouble
    counted += (now - last) / 1e9 * share
    last = now
    counted
  }

  /** Whether `seconds` have been counted, or `RanClock.cap` times them have gone by the clock. */
  def over(seconds: Double): Boolean = this.seconds() >= seconds || (System.nanoTime() - began) / 1e9 >= seconds * RanClock.cap
}

object RanClock {
  val cap: Double = 10.0

  /** Each thread of `pids`: the nanoseconds it ran and waited for a CPU. */
  def threads(pids: Seq[Long]): Map[Long, (Long, Long)] = pids.flatMap { pid =>
    Option(new File("/proc/" + pid + "/task").listFiles()).toList.flatten.flatMap { t =>
      val f = read(new File(t, "schedstat")).trim.split(' ')
      if (f.length < 2) None
      else (t.getName.toLongOption, f(0).toLongOption, f(1).toLongOption) match {
        case (Some(tid), Some(r), Some(w)) => Some(tid -> (r, w))
        case _ => None
      }
    }
  }.toMap

  private def read(f: File): String =
    try new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8") catch { case _: Throwable => "" }
}
