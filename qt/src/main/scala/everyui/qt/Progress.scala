package everyui.qt

import java.io.File

/** A wait's clock that counts the time the processes it watches were given to run, not the clock's: `roots` and every
  * process they started (Qt WebEngine's, Chrome's own), each thread as the kernel has it (/proc/<pid>/task/<tid>/schedstat:
  * the time it ran and the time it waited, runnable, for a CPU). A spell of the clock counts as much of it as the threads
  * ran of what they wanted to run (ran / (ran + waited)): all of it where nothing waited for a CPU, idle or busy, and a
  * tenth where the machine gave them a tenth of what they asked. On a starved machine (load at three times its cores,
  * another's JVM at a higher priority than the checks') a wait timed by the clock ran out while what it waited for, an
  * audio thread, a page's scroll, had barely run; counted so, it gets the same work-time it would on an idle machine,
  * and a real hang still runs it out, as fast where the machine is idle. A look counts for no more than its pause and a
  * quarter of a second, so a spell in which the waiting program itself did not run at all (stopped, its pages read back
  * from swap) is not waiting either. Without schedstat (no /proc: macOS, Windows) the clock counts as it goes. A wait
  * is also over once `Progress.cap` times its seconds have gone by the clock, whatever it counted: a bound only a hang
  * on a machine starved to a standstill reaches. */
private[qt] final class Progress(roots: Seq[Long], pause: Double) {
  private val began = System.nanoTime()
  private var last = began
  private var sampled = began
  // ms of looks not yet counted, each to its pause and a quarter of a second; ms counted
  private var pending = 0.0
  private var counted = 0.0
  // the processes watched, looked for again every two seconds (a web engine's renderer started meanwhile)
  private var pids = Progress.tree(roots)
  private var found = began
  private var before: Map[Long, (Long, Long)] = Progress.threadsOf(pids)

  /** The seconds of waiting counted so far, this look among them. */
  def seconds(): Double = {
    val now = System.nanoTime()
    pending += math.min((now - last) / 1e6, pause * 1000.0 + 250.0)
    last = now
    // (the threads read at most twice a second, each look's spell counted by the share of the last half: the walk's waits
    // read them on the thread that draws)
    if (now - sampled >= 500000000L) {
      if (now - found >= 2000000000L) {
        pids = Progress.tree(roots)
        found = now
      }
      val after = Progress.threadsOf(pids)
      var ran = 0L
      var waited = 0L
      // (a thread first seen now is counted from now: its whole life so far is not this spell's)
      after.foreach { case (t, (r, w)) =>
        before.get(t).foreach { case (r0, w0) =>
          ran += math.max(0L, r - r0)
          waited += math.max(0L, w - w0)
        }
      }
      before = after
      val share = if (ran + waited <= 0L) 1.0 else ran.toDouble / (ran + waited).toDouble
      Progress.share = share
      counted += pending * share
      pending = 0.0
      sampled = now
    }
    // (what is not yet counted by its own share, by the last one known: a wait shorter than half a second)
    (counted + pending * Progress.share) / 1000.0
  }

  /** Whether `seconds` of waiting have been counted, or `Progress.cap` times them have gone by the clock. */
  def over(seconds: Double): Boolean = this.seconds() > seconds || clock > seconds * Progress.cap

  /** The seconds gone by the clock since the wait began. */
  def clock: Double = (System.nanoTime() - began) / 1e9
}

private[qt] object Progress {
  /** How many times its seconds a wait lasts by the clock at most, however little the machine gave what it watches. */
  val cap: Double = 10.0

  // the share of the CPU the last wait read (of what its threads asked for), which a spell not yet read counts by
  @volatile private[qt] var share: Double = 1.0

  /** A wait on this process and what it started. */
  def own(pause: Double): Progress = new Progress(Seq(self), pause)

  /** This process's id (/proc/self/stat's first field), -1 without /proc. */
  lazy val self: Long = read(new File("/proc/self/stat")).takeWhile(_.isDigit).toLongOption.getOrElse(-1L)

  /** The ms the calling thread has waited, runnable, for a CPU so far (0 without schedstat). */
  def waitedHere(): Long = waitedIn(new File("/proc/thread-self/schedstat")) / 1000000L

  /** The ms this process's threads that bring a window up have waited, runnable, for a CPU so far: its first thread, the
    * calling one (the thread that draws, on the JVM another) and Qt Quick's render thread, each after the other in a
    * launch, so what a launch's time was the machine's and not its own (QtLaunchSpec compares launches by the rest). */
  def waitedStarting(): Long = {
    val here = read(new File("/proc/thread-self/stat")).takeWhile(_.isDigit).toLongOption.getOrElse(-1L)
    Option(new File("/proc/self/task").listFiles()).toList.flatten.filter { t =>
      val tid = t.getName.toLongOption.getOrElse(-2L)
      tid == self || tid == here || read(new File(t, "comm")).trim.startsWith("QSGRenderThread")
    }.map(t => waitedIn(new File(t, "schedstat"))).sum / 1000000L
  }

  // the ns waited for a CPU in a schedstat (its second field)
  private def waitedIn(f: File): Long = read(f).trim.split(' ').lift(1).flatMap(_.toLongOption).getOrElse(0L)

  /** `body` until it is true, looked at every `pause` seconds, for `seconds` of waiting counted on `roots` and what
    * they started (as a `Progress` counts it): whether it came true. */
  def until(roots: Seq[Long], seconds: Double, pause: Double = 0.1)(body: => Boolean): Boolean = {
    val p = new Progress(roots, pause)
    var yes = body
    while (!yes && !p.over(seconds)) {
      Thread.sleep(math.max(1L, (pause * 1000.0).toLong))
      yes = body
    }
    yes
  }

  /** `body` until it is true, for `seconds` of waiting counted on this process and what it started (`until`). */
  def patiently(seconds: Double, pause: Double = 0.1)(body: => Boolean): Boolean = until(Seq(self), seconds, pause)(body)

  /** The layer's loop pumped `ms` at a time until `ok` holds, for `seconds` of waiting counted on this process and what
    * it started: whether it came to hold (a spec on the layer's own thread). */
  def pumped(seconds: Double, ms: Double = 20.0)(ok: => Boolean): Boolean = {
    val p = own(ms / 1000.0)
    var yes = ok
    while (!yes && !p.over(seconds)) {
      Abi.eui_test_pump(ms)
      yes = ok
    }
    yes
  }

  /** `seconds` of waiting counted on `roots` and what they started: a settling time given as work-time, not the clock's. */
  def sleep(roots: Seq[Long], seconds: Double): Unit = {
    until(roots, seconds, math.min(0.1, seconds))(false)
    ()
  }

  /** `value` looked at every `pause` seconds until it has changed from `from` and then stayed as it is for `quiet`
    * seconds, counted on `roots` (what it read last where it never settled in `seconds`): a reading taken once what it
    * reads has finished moving, however long the machine took to move it. */
  def settled[A](roots: Seq[Long], from: A, quiet: Double, seconds: Double, pause: Double = 0.1)(value: => A): A = {
    val whole = new Progress(roots, pause)
    var now = value
    var still = new Progress(roots, pause)
    var done = false
    while (!done && !whole.over(seconds)) {
      Thread.sleep(math.max(1L, (pause * 1000.0).toLong))
      val next = value
      if (next != now) {
        now = next
        still = new Progress(roots, pause)
      } else if (now != from && still.over(quiet)) done = true
    }
    now
  }

  /** Each thread of the processes `pids`, by its id: the ns it ran and the ns it waited for a CPU. */
  def threadsOf(pids: List[Long]): Map[Long, (Long, Long)] = {
    val out = Map.newBuilder[Long, (Long, Long)]
    pids.foreach { pid =>
      Option(new File("/proc/" + pid + "/task").listFiles()).toList.flatten.foreach { t =>
        val f = read(new File(t, "schedstat")).trim.split(' ')
        if (f.length >= 2) (f(0).toLongOption, f(1).toLongOption, t.getName.toLongOption) match {
          case (Some(ran), Some(waited), Some(tid)) => out += tid -> (ran, waited)
          case _ => ()
        }
      }
    }
    out.result()
  }

  /** `roots` and every process they started, and those started, through each thread's `children` (where the kernel has
    * none of those files, every process's parent, from its `stat`). */
  def tree(roots: Seq[Long]): List[Long] = {
    val live = roots.filter(p => p > 0L && new File("/proc/" + p).isDirectory).toList
    if (live.isEmpty) Nil
    else if (new File("/proc/" + live.head + "/task/" + live.head + "/children").isFile) {
      def under(pid: Long): List[Long] = pid :: Option(new File("/proc/" + pid + "/task").listFiles()).toList.flatten
        .flatMap(t => read(new File(t, "children")).trim.split(' ').toList.flatMap(_.toLongOption)).flatMap(under)
      live.flatMap(under).distinct
    } else {
      val parents = Option(new File("/proc").listFiles()).toList.flatten.filter(_.getName.forall(_.isDigit)).flatMap { p =>
        read(new File(p, "stat")).split(')').lastOption.map(_.trim.split(' ')).flatMap(_.lift(1)).flatMap(_.toLongOption)
          .map(p.getName.toLong -> _)
      }
      val children = parents.groupMap(_._2)(_._1)
      def under(pid: Long): List[Long] = pid :: children.getOrElse(pid, Nil).flatMap(under)
      live.flatMap(under).distinct
    }
  }

  private def read(f: File): String =
    try new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8") catch { case _: Throwable => "" }
}
