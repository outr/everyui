package everyui.motion

import everyui.render.Platform

/** A reveal asked for once, kept with the data it is for (a message, an item), not with what draws it: what draws the
  * data takes it (`Reveal.scrambleOnce`), and once taken it is spent, so a view made again for the same data (a row a
  * lazy list let go and made again, a screen gone back to) shows the words as they are. The app plays it as the data
  * arrives (`play`); one not taken within `RevealCue.patience` (a row not on the screen as it arrived, scrolled to
  * later) lapses, the words then shown as they are. */
final class RevealCue {
  // when it was asked for (`Platform.ticks`), -1 for not yet; for how long; and whether it has been taken or let lapse
  private var asked: Double = -1.0
  private var lasting: Double = Reveal.duration
  private var spent: Boolean = false
  /** What draws the data now, told as the cue is played while it is drawn already. */
  private[everyui] var heard: Option[() => Unit] = None

  /** The words scrambled in over `duration` seconds, by what draws them now or, within `RevealCue.patience`, by what
    * draws them first. Played once: asked again once spent, nothing happens. */
  def play(duration: Double = Reveal.duration): Unit = if (!spent) {
    asked = Platform.ticks()
    lasting = duration
    heard.foreach(f => f())
  }

  /** Spent without playing: the words are shown as they are from now on. */
  def skip(): Unit = spent = true

  /** Whether it has been played (or skipped, or let lapse): nothing will play it again. */
  def played: Boolean = spent

  /** How long to play it for, where it was asked for and has not yet been taken, which spends it; None otherwise. One
    * asked for longer than `RevealCue.patience` ago is spent, and None. */
  def take(): Option[Double] =
    if (spent || asked < 0.0) None
    else {
      spent = true
      if (Platform.ticks() - asked > RevealCue.patience) None else Some(lasting)
    }
}

object RevealCue {
  /** How long a cue played waits to be taken, in milliseconds, before it lapses: long enough for the row it is in to be
    * made, short enough that words scrolled to later are not scrambled long after they came. */
  val patience: Double = 2000.0
}
