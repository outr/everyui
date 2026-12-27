package everyui.chat

import everyui.Color
import everyui.component.{Container, MaterialIconView}
import everyui.component.types.Semantics
import everyui.event.KeyEvent
import everyui.font.MaterialIcon
import everyui.render.Platform
import everyui.theme.{FocusLook, Theme}
import everyui.tooltip.Tooltip
import reactify.*

/** A message's mark (`MessageMark`) as it is drawn beside its time: a clock, one check, two, or two filled in the
  * accent, `glyph` across each. It follows the message's mark by itself. With `holds` it is as wide as two checks
  * whatever it shows (and while it shows none), so what is after it stays where it is as the mark moves on.
  *
  * The pointer resting on it, a press, a tap, or the focus on it with Enter shows the mark's words in a tip; a finger
  * reaches it past its edges (`Component.tapSlop`), so it takes no more room than it is drawn in. */
class MessageMarkView private[chat] (m: ChatEntry.Message, glyph: Double, holds: Boolean,
                                     keysOf: KeyEvent => Option[() => Unit]) extends Container {
  // the glyphs' circles end a twelfth inside them: two side by side, just apart
  private val step: Double = glyph * 0.88
  /** How wide it is with two checks: the widest it is. */
  private[chat] val widest: Double = glyph + step
  private val now: Val[Option[MessageMark]] = own(Val(m.mark()))
  private def stage: Option[MessageStage] = now().map(_.stage)
  private def double: Boolean = stage.exists(s => s == MessageStage.Delivered || s == MessageStage.Read)
  private[chat] def said: Option[String] = now().map(_.words).filter(_.nonEmpty)

  private def check(left: Double): MaterialIconView = {
    val g = new MaterialIconView(MaterialIcon.CheckCircleOutline, glyph)
    g.icon := MessageMarkView.icon(stage.getOrElse(MessageStage.Sent))
    g.color := (if (stage.contains(MessageStage.Read)) Theme.accentText() else Theme.muted())
    g.position.left @= left
    g
  }
  private val first: MaterialIconView = check(0.0)
  first.visible := now().nonEmpty
  children += first
  // the second check, made the first time there are two
  private var second: Option[MaterialIconView] = None
  private def follows(): Unit = {
    if (double && second.isEmpty) {
      val made = check(step)
      made.visible := double
      second = Some(made)
      children += made
    }
    // (the tip as it reads now, where it is up)
    if (Tooltip.shownFor.exists(_ eq this)) {
      if (said.isEmpty) Tooltip.hideFor(this) else tell()
    }
  }
  /** How wide what it shows is. */
  private[chat] def drawnWidth: Double = if (now().isEmpty) 0.0 else if (double) widest else glyph

  size.width := (if (holds) widest else drawnWidth)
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
  follows()

  override def kind: String = "MessageMarkView(" + m.id + ")"
}

object MessageMarkView {
  /** The glyph a stage is drawn with, once or twice over. */
  def icon(stage: MessageStage): MaterialIcon = stage match {
    case MessageStage.Sending => MaterialIcon.Schedule
    case MessageStage.Read => MaterialIcon.CheckCircle
    case _ => MaterialIcon.CheckCircleOutline
  }
}
