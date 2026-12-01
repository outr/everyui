package everyui.component

import everyui.render.Platform

/** The probes a view's paragraphs let go, kept for the next paragraph to measure in (`TextProbes`): a paragraph whose
  * words are read and done leaves its container of probes where it is, in its own children, hidden and taking no room
  * as ever, and lends it to the next, which writes its lines into the probes there, rather than making a container and
  * probes of its own and putting them in its children while the one before takes its out of its own. As an answer
  * streams in, each paragraph coming into it measures in what one before it made. Up to `ProbeShelf.most` sets are
  * kept (one lent to the paragraph still streaming, one for the next to take); each is let go, out of the children it
  * is in, once it has been idle for `TextProbes.rest` seconds, and with the paragraph it is in (lent then, it goes to
  * the paragraph measuring in it). */
private[everyui] final class ProbeShelf {
  private var sets: List[ProbeSet] = Nil
  private var waiting = false
  // when the view was last shown other words, and whether that was within `TextProbes.rest` seconds of the time before
  private var shownAt = Double.NegativeInfinity
  private var streaming = false

  /** The view shows other words: they stream in where it did so within `TextProbes.rest` seconds of the time before,
    * and only then are sets kept. Words shown once (a message in a transcript) let their probes go as they always did,
    * on the turn after they are read, rather than keeping them in their children for a second more. */
  def shown(): Unit = {
    val now = Platform.ticks()
    streaming = now - shownAt < TextProbes.rest * 1000.0
    shownAt = now
  }

  /** A set not lent lent to `into` (`TextProbes.borrow`): false where there is none. One `into` made itself is its own
    * again, off the shelf. */
  private[component] def lend(into: TextProbes): Boolean = {
    prune()
    var rest = sets
    while (rest.nonEmpty && rest.head.lentTo != null) rest = rest.tail
    rest.nonEmpty && {
      val s = rest.head
      if (s.host eq into) {
        sets = sets.filterNot(_ eq s)
        into.reclaim(s)
      }
      else {
        s.lentTo = into
        point(s.heards, into)
        into.borrow(s)
      }
      true
    }
  }

  /** `s` given back by whoever had it, its probes and what hears them as they are now. */
  private[component] def back(s: ProbeSet, probes: Vector[RichText], heards: Vector[ProbeHeard[?]]): Unit = {
    s.probes = probes
    s.heards = heards
    point(heards, null)
    s.lentTo = null
    s.idleSince = Platform.ticks()
    if (s.box.takenApart) sets = sets.filterNot(_ eq s)
    else restLater()
  }

  /** `box` and its `probes` (heard by `heards`), read and let go by `host`, kept where they are for others while the
    * words stream in (`shown`): the set kept, or null where they do not, or the shelf is full of sets lent, and `host`
    * lets them go itself. A full shelf lets its longest idle set go for it. */
  private[component] def host(host: TextProbes, box: Container, probes: Vector[RichText],
                              heards: Vector[ProbeHeard[?]]): ProbeSet = {
    prune()
    if (streaming && sets.size >= ProbeShelf.most) {
      var oldest: ProbeSet = null
      var rest = sets
      while (rest.nonEmpty) {
        val s = rest.head
        if (s.lentTo == null && (oldest == null || s.idleSince < oldest.idleSince)) oldest = s
        rest = rest.tail
      }
      if (oldest != null) {
        sets = sets.filterNot(_ eq oldest)
        oldest.host.release(oldest)
      }
    }
    if (!streaming || sets.size >= ProbeShelf.most) null
    else {
      val s = new ProbeSet(host, box, probes, heards)
      point(heards, null)
      s.idleSince = Platform.ticks()
      sets = sets :+ s
      restLater()
      s
    }
  }

  /** `s`'s host is being taken apart: lent, the set goes to the one measuring in it (`TextProbes.inherit`), else it is
    * let go with the host. */
  private[component] def hostGone(s: ProbeSet): Unit = {
    sets = sets.filterNot(_ eq s)
    if (s.lentTo != null && !s.lentTo.ownerGone) s.lentTo.inherit(s)
  }

  /** Every set not lent let go (the view taken apart, whose paragraphs take theirs apart with them). */
  def dispose(): Unit = sets = Nil

  // sets taken apart (with what they were in) forgotten
  private def prune(): Unit = if (sets.exists(_.box.takenApart)) sets = sets.filterNot(_.box.takenApart)

  private def point(heards: Vector[ProbeHeard[?]], to: TextProbes): Unit = {
    var i = 0
    while (i < heards.size) {
      heards(i).to = to
      i += 1
    }
  }

  // the sets idle for `TextProbes.rest` seconds let go: one timer at a time, waiting again while some are kept
  private def restLater(): Unit = if (!waiting) {
    waiting = true
    Platform.after(TextProbes.rest, () => {
      waiting = false
      val now = Platform.ticks()
      prune()
      var rest = sets
      while (rest.nonEmpty) {
        val s = rest.head
        if (s.lentTo == null && (now - s.idleSince) / 1000.0 >= TextProbes.rest) {
          sets = sets.filterNot(_ eq s)
          s.host.release(s)
        }
        rest = rest.tail
      }
      if (sets.nonEmpty) restLater()
    })
  }
}

private[everyui] object ProbeShelf {
  /** How many sets a shelf keeps: one lent to the paragraph still streaming, and one for the next to take. */
  val most: Int = 2
}
