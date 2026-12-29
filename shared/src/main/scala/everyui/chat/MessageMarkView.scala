package everyui.chat

import everyui.Color
import everyui.component.{Component, Container, MaterialIconView}
import everyui.component.types.Semantics
import everyui.easing.Easing
import everyui.event.KeyEvent
import everyui.font.MaterialIcon
import everyui.motion.{Keyframe, ReduceMotion, Track}
import everyui.perf.Quality
import everyui.render.Platform
import everyui.task.{Frames, PartialAnimate, TaskInstance, sequential, synchronous}
import everyui.theme.{FocusLook, Theme}
import everyui.tooltip.Tooltip
import reactify.*

import scala.concurrent.duration.*

/** A message's mark (`MessageMark`) as it is drawn beside its time or under its bubble: one glyph, `glyph` across, that changes as the
  * message moves along (a clock, a check, a check in a circle, a check in a filled one in the accent), at once and in
  * the same place. It follows the message's mark by itself. With `holds` it keeps its width while it shows none, so
  * what is after it stays where it is.
  *
  * While the message is still on its way (`MessageMark.moving`) the glyph moves where it is, run by the platform
  * (`Component.motion`): the clock turns, a check breathes quietly. As the stage changes while it shows, the next glyph
  * grows over the last in under a third of a second, and rests. Neither where less motion is asked for (`ReduceMotion`), and
  * no change for a message drawn at its stage already.
  *
  * The pointer resting on it, a press, a tap, or the focus on it with Enter shows the mark's words in a tip; a finger
  * reaches it past its edges (`Component.tapSlop`), so it takes no more room than it is drawn in. */
class MessageMarkView private[chat] (m: ChatEntry.Message, glyph: Double, holds: Boolean,
                                     keysOf: KeyEvent => Option[() => Unit]) extends Container {
  /** How wide it is while it shows a mark, whichever. */
  private[chat] val room: Double = glyph
  private val now: Val[Option[MessageMark]] = own(Val(m.mark()))
  private def stage: MessageStage = now().map(_.stage).getOrElse(MessageStage.Sent)
  private[chat] def said: Option[String] = now().map(_.words).filter(_.nonEmpty)

  /** The glyph, as its stage draws it: each of them round the middle of the mark. */
  private[chat] val drawn: MaterialIconView = {
    val g = new MaterialIconView(MaterialIcon.CheckCircleOutline, glyph)
    g.icon := MessageMarkView.icon(stage)
    g.color := (if (stage == MessageStage.Read) Theme.accentText() else Theme.muted())
    g.font.size := glyph * MessageMarkView.scale(stage)
    g.position.left := glyph * (1.0 - MessageMarkView.scale(stage)) / 2.0
    g.position.top := glyph * (1.0 - MessageMarkView.scale(stage)) / 2.0
    g.visible := now().nonEmpty
    g
  }
  children += drawn
  // how it moves while the message is on its way, made the first time one is
  private var moves = false
  private def moved(): Unit = if (!moves && now().exists(_.moving)) {
    moves = true
    drawn.motion := (if (now().exists(_.moving) && !ReduceMotion()) MessageMarkView.motion(stage) else Nil)
  }

  // the stage drawn last, and the change to the one drawn now: the glyph before it, under it until it is done
  private var was: Option[MessageStage] = now().map(_.stage)
  private var under: Option[MaterialIconView] = None
  private var stepping: Option[TaskInstance] = None
  private def stepped(): Unit = {
    stepping.foreach(_.cancel())
    stepping = None
    drawn.scale @= 1.0
    under.foreach { g =>
      under = None
      children -= g
      g.dispose()
    }
  }
  private def step(from: MessageStage): Unit = {
    stepped()
    if (Component.inWindow(this) && Quality.glides && !ReduceMotion()) {
      val to = stage
      val last = new MaterialIconView(MessageMarkView.icon(from), glyph * MessageMarkView.scale(from))
      last.color @= (if (from == MessageStage.Read) Theme.accentText() else Theme.muted())
      last.position.left @= glyph * (1.0 - MessageMarkView.scale(from)) / 2.0
      last.position.top @= glyph * (1.0 - MessageMarkView.scale(from)) / 2.0
      under = Some(last)
      children @= Vector(last, drawn)
      // (the filled circle fills the one it grows in, which stays whole under it until it is nearly filled, its check seen
      // through the filled one's; any other goes as the next comes)
      val fills = from == MessageStage.Delivered && to == MessageStage.Read
      def at(t: Double): Unit = {
        drawn.scale @= MessageMarkView.small + (1.0 - MessageMarkView.small) * t
        last.opacity @= math.max(0.0, if (fills) math.min(1.0, (0.95 - t) / 0.35) else 1.0 - t * 1.6)
      }
      at(0.0)
      stepping = Some(sequential(PartialAnimate(() => 0.0, (t: Double) => at(t), () => 1.0)
        .in(MessageMarkView.change).easing(Easing.cubicOut), synchronous(stepped())).start())
      // (where the app runs no frame loop nothing would step it: there at once)
      if (!Frames.running) stepped()
    }
  }

  private def follows(): Unit = {
    val to = now().map(_.stage)
    val from = was
    was = to
    moved()
    if (from != to) {
      if (from.nonEmpty && to.nonEmpty) step(from.get) else stepped()
    }
    // the tip as it reads now, where it is up
    if (Tooltip.shownFor.exists(_ eq this)) {
      if (said.isEmpty) Tooltip.hideFor(this) else tell()
    }
  }

  size.width := (if (holds || now().nonEmpty) glyph else 0.0)
  size.height @= glyph
  radius @= glyph / 2.0
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
  focusable := now().nonEmpty
  semantics := said.map(w => Semantics.button(w)).getOrElse(Semantics.Plain)
  cursor := (if (said.nonEmpty) "pointer" else "default")
  tapSlop := now().nonEmpty

  // its words in a tip now, without waiting
  private def tell(): Unit = Tooltip.askFor(this, () => said, now = true)
  private var tapped = 0
  Tooltip.maybe(this)(() => said)
  event.click.attach { e =>
    if (said.nonEmpty) {
      e.consume()
      tell()
      // (no pointer to leave it after a finger's tap: up as long as one a finger held up)
      if (e.finger) {
        tapped += 1
        val mine = tapped
        Platform.after(Tooltip.held, () => if (mine == tapped && !takenApart) Tooltip.hideFor(this))
      }
    }
  }
  override def keysFor(e: KeyEvent): Option[() => Unit] = keysOf(e)

  now.attach(_ => follows())
  moved()
  onDispose(() => stepping.foreach(_.cancel()))

  override def kind: String = "MessageMarkView(" + m.id + ")"
}

object MessageMarkView {
  /** The glyph a stage is drawn with: told apart by its shape, not by its colour alone. */
  def icon(stage: MessageStage): MaterialIcon = stage match {
    case MessageStage.Sending => MaterialIcon.Schedule
    case MessageStage.Sent => MaterialIcon.Check
    case MessageStage.Delivered => MaterialIcon.CheckCircleOutline
    case MessageStage.Read => MaterialIcon.CheckCircle
  }
  /** How large a stage's glyph is drawn for its shape to be as wide as the others' circles: the check alone is seven
    * eighths of them in its font. */
  def scale(stage: MessageStage): Double = if (stage == MessageStage.Sent) 1.15 else 1.0

  /** How a stage's glyph moves while its message is on its way: the clock once round in two and a half seconds, a check
    * down to under half its strength and back in two. A message read is where it was going, so its glyph is still. */
  def motion(stage: MessageStage): List[Track] = stage match {
    case MessageStage.Sending => List(turn)
    case MessageStage.Read => Nil
    case _ => List(breath)
  }
  private val turn: Track = Track(Track.Rotation, 2.5, List(Keyframe(0.0, 0.0), Keyframe(1.0, 2.0 * math.Pi)))
  private val breath: Track = Track(Track.Opacity, 2.0, List(Keyframe(0.0, 1.0), Keyframe(0.5, 0.45), Keyframe(1.0, 1.0)))
  // how long the change to the next stage takes, and how small its glyph starts
  private val change: FiniteDuration = 300.millis
  private val small: Double = 0.3
}
