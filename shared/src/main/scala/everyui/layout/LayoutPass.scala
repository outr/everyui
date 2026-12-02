package everyui.layout

import everyui.async.Task
import everyui.component.{Component, Container}
import everyui.render.Platform

/** When containers lay out. A change that moves a container's children (its children, its size, its padding, a child's
  * size) asks for the container to be laid out rather than laying it out there and then; the pass lays out what was
  * asked for, the deepest container first, in a loop.
  *
  * So a cascade is iterative instead of nested: a child's layout that changes its size asks for its parent, and the
  * parent is laid out once the children under it are done, rather than inside the child's layout, while the parent's
  * own layout is still placing. On a JVM the nesting only costs time; on a Roku, whose stack is about 120 frames and
  * whose callbacks have a time limit, a form's nested layouts ran out of both.
  *
  * Outside a batch a request is laid out at once, so a size read right after a change is the laid-out one. Inside
  * `batch` (a screen building its UI, the reading direction changing) the requests wait for the end of it: one pass
  * over everything the batch touched. Where sizes are held back to be read together (`MeasuredFeature.withBatch`) and
  * some are still to be read, they wait for that instead, and are laid out once with the sizes read, not first with
  * sizes not yet known. */
object LayoutPass {
  private var pending: List[Container] = Nil
  private var batches: Int = 0
  private var flushing: Boolean = false

  /** Lay `container` out: now, or at the end of the batch or pass under way. A container asking while it is being
    * laid out is already being placed. Asked on another thread (a component changed on a worker, `Hop`), it is laid
    * out on the drawing thread's next turn: what waits to be laid out and the batches are that thread's alone, as two
    * threads at them lost what one of them asked for, or left a batch open that held every layout after it. */
  def request(container: Container): Unit =
    if (Platform.onDrawingThread()) ask(container) else Platform.later(() => ask(container))

  private def ask(container: Container): Unit = if (!container.placing && container.laidBy.nonEmpty) {
    // at rest (a tab not in front, the window away: `Activity`), laid out once it wakes
    if ((container.restsUnder != null || container.restState != null) && everyui.component.Activity.restsNow(container))
      everyui.component.Activity.oweLayout(container)
    else asked(container)
  }

  private def asked(container: Container): Unit = {
    if (!container.layoutPending) {
      container.layoutPending = true
      pending = container :: pending
    }
    if (batches == 0 && !waits) flush()
  }

  /** Whether a batch holds layout now (`batch`, `batched`), on the drawing thread. */
  def holding: Boolean = batches > 0 && Platform.onDrawingThread()

  /** `f` once the batch under way closes, before what it asked for is laid out (`batch`): now where none is open. What
    * places its own children (a `VirtualList`) places them once for a batch, with everything the batch changed, rather
    * than at each step of it (a workspace switch handed a list its items, then its width, then what it showed). */
  def whenClosed(f: () => Unit): Unit = if (!holding) f() else closing = f :: closing
  private var closing: List[() => Unit] = Nil
  // what waited for the batch to close, run in the order it asked, and what that asks in turn
  private def closed(): Unit = while (closing.nonEmpty && batches == 0) {
    val waiting = closing.reverse
    closing = Nil
    waiting.foreach(f => f())
  }

  /** Run `f` with layout held until it is done, then lay out everything it asked for in one pass. On another thread,
    * just `f`: what it asks for is laid out on the drawing thread (`request`). */
  def batch[T](f: => T): T = if (!Platform.onDrawingThread()) f else {
    batches += 1
    try f
    finally close()
  }

  /** `task`, with layout held from its start until it completes (or, if it completes later, until its start returns,
    * or the last `turn` it went on to returns: a task waiting on something else, a download say, holds nothing up).
    * The outermost batch lays out what it asked for on a turn of its own (`Platform.later`), then completes: a batch
    * ends at the bottom of a chain of callbacks, whose nesting a Roku's small stack cannot also carry a screen's
    * layout under. A task that throws as it starts, or as it goes on after a `turn`, releases the batch on its way
    * out: held, every layout after it waited for a batch that never closed, and nothing on the screen was laid out
    * again. Started on another thread, it starts on the drawing thread's next turn, whose alone the batches are. */
  def batched[T](task: Task[T]): Task[T] = Task.async[T] { done =>
    if (Platform.onDrawingThread()) hold(task, done) else Platform.later(() => hold(task, done))
  }

  private def hold[T](task: Task[T], done: T => Unit): Unit = {
    var open = true
    batches += 1
    // let go of the batch where the task has stopped short of completing on anything but a turn of its own
    def letGo(): Unit = if (open) {
      if (carried > 0) waiting = waiting :+ (() => letGo())
      else {
        open = false
        release(() => ())
      }
    }
    try {
      task.map { value =>
        if (open) {
          open = false
          release(() => done(value))
        } else done(value)
      }.start()
    } finally letGo()
  }

  /** Turns under way that carry a batch across (`turn`), and the batches waiting to see whether the task they hold
    * goes on past them. */
  private var carried: Int = 0
  private var waiting: List[() => Unit] = Nil

  /** A turn of its own (`Platform.later`, from a fresh stack) between the parts of a long piece of work in a
    * `batched` task, with the batch held across it: a screen built over several turns, so no one turn holds the whole
    * of it (a Roku stops one that runs too long), still laid out once, when it is done. Outside a batch, or off the
    * drawing thread, just a turn. */
  def turn: Task[Unit] = Task.async[Unit] { done =>
    if (!Platform.onDrawingThread() || batches == 0) Platform.later(() => done(()))
    else {
      batches += 1
      carried += 1
      Platform.later(() => {
        // the batch is the task's own again before it goes on, so its completing lays out first and completes after
        carried -= 1
        batches -= 1
        if (batches == 0) {
          closed()
          flush()
        }
        try done(())
        finally {
          val asked = waiting
          waiting = Nil
          asked.foreach(f => f())
        }
      })
    }
  }

  // a task that went on on a worker lets go of its batch on the drawing thread
  private def release(next: () => Unit): Unit =
    if (!Platform.onDrawingThread()) Platform.later(() => release(next))
    else {
      batches -= 1
      if (batches == 0) Platform.later(() => {
        closed()
        flush()
        next()
      })
      else next()
    }

  /** Lay out every container asked for, the deepest first, until none is left: all those at the deepest level, then
    * the deepest of what is left and what they asked for. A level at a time rather than a container at a time: finding
    * the deepest of a thousand rows for each row was a pass over them all for each. Asked on another thread, on the
    * drawing thread's next turn. */
  def flush(): Unit = if (!Platform.onDrawingThread()) Platform.later(() => flush()) else if (!flushing) {
    flushing = true
    everyui.perf.PerfCounters.flushed()
    val timed = everyui.debug.Debug.perf
    val began = if (timed) Platform.ticks() else 0.0
    try {
      while (pending.nonEmpty) {
        // (in loops, in their order: the tuples and lists of a pass made each frame a reply streams in cost more than
        // the pass)
        var deepest = 0
        var at = pending
        while (at.nonEmpty) {
          deepest = math.max(deepest, depthOf(at.head))
          at = at.tail
        }
        var level: List[Container] = Nil
        var rest: List[Container] = Nil
        at = pending
        while (at.nonEmpty) {
          if (depthOf(at.head) == deepest) level = at.head :: level else rest = at.head :: rest
          at = at.tail
        }
        pending = rest.reverse
        level = level.reverse
        while (level.nonEmpty) {
          level.head.layoutPending = false
          level.head.placeNow()
          level = level.tail
        }
      }
      // and, where an app asks, looked over for what now lies over its neighbour
      Overlaps.laidOut()
      // and for what a screen reader, the keys or the eyes would miss
      everyui.access.Access.laidOut()
      // and for what its live parts now say
      everyui.access.LiveRegions.changed()
    } finally {
      flushing = false
      if (timed) everyui.debug.DebugPerf.laidOut(Platform.ticks() - began)
    }
  }

  /** Ask for `root` and every container under it, in one pass: the reading direction changed. */
  def relayout(root: Container): Unit = batch {
    var left: List[Component] = List(root)
    while (left.nonEmpty) {
      val c = left.head
      left = c.childComponents.toList ++ left.tail
      // by dispatch, not a type test: the Roku compiler tests only case classes by type
      c.requestLayout()
    }
  }

  private def close(): Unit = {
    batches -= 1
    if (batches == 0) closed()
    if (batches == 0 && !waits) flush()
  }

  /** Lay out what has been asked for so far, inside a batch as outside one, unless it waits for sizes still to be read
    * (`MeasuredFeature.layoutWaits`): what is about to be put on the screen, laid out before it is drawn. */
  def settle(): Unit = if (!Platform.onDrawingThread()) Platform.later(() => settle()) else if (!waits) flush()

  // whether what is asked for waits for the sizes held back to be read (`MeasuredFeature.layoutWaits`), which lays it
  // out then, once, rather than now with sizes not yet known and again once they are
  private def waits: Boolean = everyui.component.feature.MeasuredFeature.layoutWaits

  private def depthOf(c: Component): Int = {
    var d = 0
    var at = c.parent()
    while (at.nonEmpty) {
      d += 1
      at = at.get.parent()
    }
    d
  }
}
