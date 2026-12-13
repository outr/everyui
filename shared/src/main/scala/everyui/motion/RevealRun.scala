package everyui.motion

import everyui.component.{Component, RichText, TextView}
import everyui.render.Platform

/** One reveal under way (`Reveal.scramble`): `targets`, in reading order, settled one letter after another across them
  * all over `duration` seconds, a frame at a time (`Platform.nextFrame`) until the last has settled, and nothing asked
  * of the platform after. Each target is its own while it plays: a reveal started on it later takes it over, and this
  * one leaves it be. */
private[everyui] final class RevealRun(targets: Vector[Component], duration: Double) {
  // where each target's letters start among them all, in their order, and how many there are
  private val starts: Vector[Int] = {
    var at = 0
    var out: List[Int] = Nil
    var i = 0
    while (i < targets.length) {
      out = at :: out
      at += RevealRun.lengthOf(targets(i))
      i += 1
    }
    out.reverse.toVector
  }
  private val total: Int =
    if (targets.isEmpty) 0 else starts(targets.length - 1) + RevealRun.lengthOf(targets(targets.length - 1))
  // a seed of its own, so words drawn side by side do not scramble alike
  private val seed: Int = total % 977 + targets.length * 131
  private var began: Double = 0.0
  // the places (in `targets`) of those still scrambled
  private var live: List[Int] = Nil
  private val next: () => Unit = () => step()

  def start(): Unit = {
    began = Platform.ticks()
    var i = targets.length - 1
    while (i >= 0) {
      live = i :: live
      i -= 1
    }
    targets.foreach(t => RevealRun.own(t, this))
    step()
  }

  private def step(): Unit = {
    val gone = Platform.ticks() - began
    val fraction = gone / (duration * 1000.0)
    val frame = (gone / Reveal.flicker).toInt
    // ended early where less motion is asked for, or where a selection reaches into it (what is copied is the words)
    val ending = fraction >= 1.0 || ReduceMotion() || selected()
    val reached = Reveal.settledAt(total, fraction)
    var still: List[Int] = Nil
    var rest = live
    while (rest.nonEmpty) {
      val i = rest.head
      rest = rest.tail
      val t = targets(i)
      if (!t.takenApart && RevealRun.ownedBy(t, this)) {
        val settled = reached - starts(i)
        if (ending || settled >= RevealRun.lengthOf(t)) RevealRun.settle(t)
        else {
          RevealRun.draw(t, settled, frame, seed)
          still = i :: still
        }
      }
    }
    live = still.reverse
    everyui.task.Frames.wake()
    if (live.nonEmpty) Platform.nextFrame(next)
  }

  private def selected(): Boolean = Platform.selectsText() && {
    var held = false
    var rest = live
    while (!held && rest.nonEmpty) {
      held = targets(rest.head).node.holdsSelection()
      rest = rest.tail
    }
    held
  }
}

object RevealRun {
  private[motion] def lengthOf(c: Component): Int = c match {
    case t: TextView => t.revealWords.length
    case r: RichText => Reveal.lengthOf(r.runs())
    case _ => 0
  }

  private[motion] def own(c: Component, run: AnyRef): Unit = c match {
    case t: TextView => t.revealedBy = run
    case r: RichText => r.revealedBy = run
    case _ => ()
  }

  private[motion] def ownedBy(c: Component, run: AnyRef): Boolean = c match {
    case t: TextView => t.revealedBy eq run
    case r: RichText => r.revealedBy eq run
    case _ => false
  }

  private[motion] def draw(c: Component, settled: Int, frame: Int, seed: Int): Unit = c match {
    case t: TextView => t.drawScramble(Reveal.scrambled(t.revealWords, settled, frame, seed))
    case r: RichText => r.drawScramble(Reveal.scrambledRuns(r.runs(), settled, frame, seed))
    case _ => ()
  }

  private[motion] def settle(c: Component): Unit = c match {
    case t: TextView =>
      t.revealedBy = null
      t.settleScramble()
    case r: RichText =>
      r.revealedBy = null
      r.settleScramble()
    case _ => ()
  }
}
