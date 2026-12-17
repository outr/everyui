package everyui.chat

import everyui.component.{Container, TextView}
import everyui.component.types.{FontWeight, Semantics, TextDirection}
import everyui.render.Platform
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One answer under a message (`QuickReply`): a pill in the theme's accent, edged and lightly washed, its words in the
  * size of a message's. Pressed it is filled with the accent; `dimmed` (another of its group pressed), it is drawn
  * faint but still answers. A click, a tap, Enter or Space is `press`. `tall` makes it a thumb's height (a touch screen,
  * a remote), and its words wrap within `widest`. With a fine pointer its tooltip is the reply's `full` words, where they
  * are not its label (`QuickReply.tip`). */
class QuickReplyChip(val reply: QuickReply, tall: Boolean, widest: => Double, press: () => Unit) extends Container {
  /** Whether it is the answer given: filled. */
  val pressed: Var[Boolean] = own(Var(false))
  /** Whether another of its group is the answer given: faint, still pressable. */
  val dimmed: Var[Boolean] = own(Var(false))

  // the sizes it is drawn at (`QuickReplies.defaults.look`), read as it is made
  private val repliesLook: QuickRepliesLook = QuickReplies.defaults.look()
  private val lit: Val[Boolean] = own(Val(focusShown() || event.pointer.hover()))
  private val words: TextView = new TextView {
    content @= reply.label
    direction @= TextDirection.Auto
    font.size @= repliesLook.points
    font.weight @= FontWeight.Medium
    color := (if (pressed()) Theme.onAccent() else Theme.accentText())
    maxWidth := math.max(repliesLook.padX, widest - repliesLook.padX * 2.0)
  }
  private val least: Double = if (tall) repliesLook.tallHeight else repliesLook.height

  size.width := words.size.width() + repliesLook.padX * 2.0
  size.height := math.max(least, words.size.height() + repliesLook.padY * 2.0)
  // a pill on one line; wrapped, a box with the corners one line would have
  radius := math.min(size.height() / 2.0, least / 2.0)
  words.position.center := size.center()
  words.position.middle := size.middle()
  backgroundColor := (if (pressed()) (if (lit()) Theme.accentLit() else Theme.accent())
    else if (focusShown())
      FocusLook.groundOf(Theme.accent().withAlpha(0.2),
        Theme.accent().withAlpha(if (event.pointer.hover()) 0.2 else 0.08))
    else Theme.accent().withAlpha(if (lit()) 0.2 else 0.08))
  // the focus a ring: the text colour round a filled one, the accent's full strength round the rest
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.text()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := (if (focusShown() && pressed()) FocusLook.ringOf(Theme.text())
    else if (focusShown()) FocusLook.ringOf(Theme.accent()) else if (pressed()) Theme.accent()
    else Theme.accent().withAlpha(0.6))
  opacity := (if (dimmed() && !pressed()) repliesLook.faint else 1.0)
  semantics := Semantics.toggle(QuickReply.said(reply), pressed())
  // its answer in full, where that is more than its label, as a tip: with a fine pointer only, never for a finger held
  if (Platform.pointerSupport()) tooltip @= QuickReply.tip(reply)
  focusable @= true
  tapSlop @= true
  cursor @= "pointer"
  children += words
  event.click.attach { e =>
    e.consume()
    press()
  }
  // (Space presses, as Enter does, and Escape and Back go back to the message: its answers' keys, `QuickReplies.keys`)

  /** Pressed, as a click or Space presses it. */
  def choose(): Unit = press()

  override def kind: String = "QuickReplyChip"
}

object QuickReplyChip {
  /** Its words' size: a message's. */
  val points: Double = 14.0
  /** How tall it is at least: with a mouse, and for a thumb or across a room. */
  val height: Double = 32.0
  val tallHeight: Double = 40.0
  val padX: Double = 16.0
  val padY: Double = 6.0
  /** How opaque a chip is while another of its group is pressed. */
  val faint: Double = 0.7
}
