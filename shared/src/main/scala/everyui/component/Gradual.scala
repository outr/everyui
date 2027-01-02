package everyui.component

import everyui.render.Platform

/** Something long being made over several frames, what is in sight of it made already (a very long message's Markdown,
  * `everyui.markdown.MarkdownBuild`): `Gradual.add` has it made on, a part a frame. */
private[everyui] trait Gradual {
  /** What it is being made in: its work waits while that is not on the screen, and ends with it. */
  def at: Component

  /** How far out of sight it is, in pixels: 0 while any of it shows. The nearest is made first. */
  def away: Double

  /** How long a frame it may spend, in milliseconds: none, and the rest is made at once. */
  def budget: Option[Double]

  /** The next parts made: one, and more while `Platform.ticks` is before `ends`. */
  def step(ends: Double): Unit

  /** All the rest made now. */
  def finish(): Unit

  /** Whether there is nothing left to make. */
  def done: Boolean
}

/** What is being made over frames (`Gradual`), all of it sharing one budget a frame, what is nearest the view first.
  * The frames are asked of the platform (`Platform.nextFrame`) only while something waits, and for nothing once all is
  * made. What needs all of a part of the app (the focus looking for where to go, every word selected) has it finished
  * first (`finishIn`). */
private[everyui] object Gradual {
  private var waiting: Vector[Gradual] = Vector.empty
  // whether a frame has been asked for
  private var asked = false

  /** How many wait to be made on: for a spec. */
  def count: Int = waiting.size

  /** `g` made on from the frame after the next, which draws what is made of it so far. */
  def add(g: Gradual): Unit = if (!g.done && !waiting.exists(_ eq g)) {
    waiting = waiting :+ g
    if (!asked) {
      asked = true
      Platform.nextFrame(() => Platform.nextFrame(() => run()))
    }
  }

  /** `g` made on no more: whole, or taken apart. */
  def drop(g: Gradual): Unit = if (waiting.nonEmpty) waiting = waiting.filterNot(_ eq g)

  /** What is being made in `root` (or is it) made whole now. Next to nothing where nothing waits, which is nearly
    * always. */
  def finishIn(root: Component): Unit = if (waiting.nonEmpty)
    waiting.filter(g => within(g.at, root)).foreach(_.finish())

  private def within(c: Component, root: Component): Boolean = {
    var at = c
    while (at != null && !(at eq root)) at = at.parent.get match {
      case Some(p) => p
      case None => null
    }
    at != null
  }

  private def run(): Unit = {
    asked = false
    park()
    try {
      var ends = -1.0
      var more = waiting.nonEmpty
      while (more) {
        val g = nearest()
        // (off the list while it is made, so that one that fails is not made again every frame)
        drop(g)
        g.budget match {
          case None => g.finish()
          case Some(ms) =>
            if (ends < 0.0) ends = Platform.ticks() + ms
            g.step(ends)
        }
        if (!g.done) waiting = waiting :+ g
        more = waiting.nonEmpty && Platform.ticks() < ends
      }
    } finally if (waiting.nonEmpty && !asked) {
      asked = true
      Platform.nextFrame(() => run())
    }
  }

  // what is out of sight (a tab behind, the window away) or taken apart off the list: the first waits, costing nothing,
  // until it is on the screen again
  private def park(): Unit = {
    val (on, off) = waiting.partition(g => !g.at.takenApart && Activity.activeOf(g.at))
    waiting = on
    off.foreach(g => if (!g.at.takenApart) g.at.isActive.once(_ => if (!g.at.takenApart) add(g), (shown: Boolean) => shown))
  }

  private def nearest(): Gradual = {
    var best = waiting.head
    var far = best.away
    var i = 1
    while (i < waiting.size && far > 0.0) {
      val d = waiting(i).away
      if (d < far) {
        best = waiting(i)
        far = d
      }
      i += 1
    }
    best
  }
}
