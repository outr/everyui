package everyui.component

import everyui.component.types.{BusyMotion, Plain, Semantics}
import everyui.font.MaterialIcon
import everyui.motion.{Keyframe, ReduceMotion, Track}
import everyui.render.Nodes
import reactify.{Val, Var}

/** youi's `MaterialIconView`: one Material Icons glyph, `points` pixels square; `icon` changes it, `color` tints it.
  * While `busy`, the glyph itself moves, run by the platform as any `motion` is, with nothing drawn over it: a turning
  * glyph (Sync, Refresh, an hourglass: `BusyMotion.of`) turns, once every 1.3 seconds, and any other breathes, fading
  * slowly down and back; `busyMotion` chooses either. Where less motion is asked for (`ReduceMotion`) it stands still
  * at half strength instead.
  *
  * A glyph is a letter of the icon font, so to whatever reads the screen it is no word: it is passed over (the web's
  * `aria-hidden`), and stays out of the name of the row or the button that holds it, until it says something itself:
  * given `semantics` (`Semantics(label = "Pinned")`), a `tooltip` or an `accessibleDescription`, a click it answers, or
  * the focus it takes. */
class MaterialIconView(initial: MaterialIcon = MaterialIcon.Empty,
                       points: Double = everyui.theme.Theme.density().of(24.0))
  extends TextView(Nodes.icon(initial.glyph, points)) {
  val icon: Var[MaterialIcon] = own(Plain[MaterialIcon](initial))
  /** At work: the glyph breathes until it is set back. */
  val busy: Var[Boolean] = own(Plain[Boolean](false))
  /** How it moves while busy: by its glyph (`Auto`, the default), or always turning or breathing. */
  lazy val busyMotion: Var[BusyMotion] = {
    val v = own(Plain[BusyMotion](BusyMotion.Auto))
    v.attach(_ => if (busy()) breathe())
    v
  }
  // the glyph's own motion, and how strong it is drawn, while it is not busy
  private var rest: Option[(List[Track], Double)] = None
  // the text view's font starts as the default family at 16px: the glyph needs its own face, at its own size
  font.family @= "Material Icons"
  font.size @= points
  private def breathe(): Unit = {
    if (busy()) {
      if (rest.isEmpty) rest = Some((motion(), opacity()))
      if (ReduceMotion()) {
        motion @= Nil
        opacity @= stillStrength
      }
      else {
        opacity @= rest.get._2
        val how = if (busyMotion() == BusyMotion.Auto) BusyMotion.of(icon()) else busyMotion()
        motion @= List(if (how == BusyMotion.Spin) MaterialIconView.turn else MaterialIconView.breath)
      }
    }
    else rest.foreach { case (tracks, strength) =>
      rest = None
      motion @= tracks
      opacity @= strength
    }
  }
  // whether it breathes: busy, where it may move; made only once it is first busy
  private lazy val moving: Val[Boolean] = {
    val v = own(Val(busy() && !ReduceMotion()))
    v.attach(_ => breathe())
    v
  }
  busy.attach { b =>
    if (b) moving
    breathe()
  }
  // another glyph: drawn, and while it is busy, moved as it moves (another way of moving is heard by `busyMotion`, made
  // only once something sets it or it is first busy)
  icon.attach { i =>
    content @= i.glyph
    if (busy() && busyMotion() == BusyMotion.Auto) breathe()
  }
  /** How strong a busy glyph is drawn where it may not move: half, unless something else marks it (a button tints it
    * in the accent). */
  protected def stillStrength: Double = MaterialIconView.still
  // passed over by a reader while it has nothing of its own to say
  override private[everyui] def wordless: Boolean =
    !clickHeard && semantics() == Semantics.Plain && tooltip().isEmpty && describedNow.isEmpty && !focusable()
  override private[everyui] def saysAnew(): Unit = sayHidden()
  override lazy val focusable: Var[Boolean] = {
    val v = own(Plain[Boolean](false))
    v.attach(_ => sayHidden())
    v
  }
  // (said outright: asking would make the semantics, the tip and the focus of every icon there is)
  node.setReaderHidden(true)
  // a glyph is drawn whole: one cut short is nothing
  override private[everyui] def keepsToBox: Boolean = false

  override def kind: String = "MaterialIconView(" + icon().name + ")"
}

object MaterialIconView {
  /** A busy glyph's breath: from whole down to a third and back over two seconds. */
  val breath: Track = Track(Track.Opacity, 2.0, List(Keyframe(0.0, 1.0), Keyframe(0.5, 0.35), Keyframe(1.0, 1.0)))
  /** A busy turning glyph's turn: once round its centre every 1.3 seconds, at an even pace. */
  val turn: Track = Track(Track.Rotation, 1.3, List(Keyframe(0.0, 0.0), Keyframe(1.0, 2.0 * math.Pi)))
  /** How strong a busy glyph is drawn where it may not move. */
  val still: Double = 0.5
}
