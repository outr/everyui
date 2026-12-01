package everyui.component

import reactify.reaction.{Reaction, ReactionStatus}

/** What a probe's read is heard by (`TextProbes`): the probes measuring now, `to`, which a probe handed on to others
  * (`ProbeShelf`) is pointed at in turn, rather than a function of each that measured it left attached to it. */
private[component] final class ProbeHeard[T](var to: TextProbes) extends Reaction[T] {
  override def apply(value: T, previous: Option[T]): ReactionStatus = {
    if (to != null) to.heard()
    ReactionStatus.Continue
  }
}
