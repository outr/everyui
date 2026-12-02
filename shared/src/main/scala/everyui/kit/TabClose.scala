package everyui.kit

import everyui.Color
import everyui.component.{Component, Container, MaterialIconView}
import everyui.component.types.Semantics
import everyui.event.{Key, PointerEvent}
import everyui.focus.Focus
import everyui.i18n.Words
import everyui.render.Platform
import everyui.theme.{FocusLook, Lighting, Theme}
import reactify.*

/** A closable tab's close target (`TabItem`): the room round its × that closes it, at least 24 px square with a fine
  * pointer and 44 without one, centred on the glyph and over the tab's padding, so the tab is no wider; what it draws
  * (its plate, its ring) is 20 px round the glyph either way, clear of the words. It lies under the tab's words; the
  * tab tells a click in its target apart (`holds`, `TabItem.closeHolds`): it closes, and anywhere else on the tab shows
  * the tab. A tab makes it only once the pointer comes onto the target, a press lands in it or the tab has the focus,
  * so a tab never pointed at nor focused carries no more than its glyph.
  *
  * It shows what the pointer does through the tab's lighting (`Lighting.hover`): a hovering pointer over it a round
  * plate in the theme's lit tone, the glyph brightened; a press, a finger's too, the same until it lets go, and a finger
  * leaves nothing lit. Tab reaches it where keys drive the app, its focus drawn as the app's look says (`Focus.decorate`,
  * `Theme.focusLook`, only once the keys moved it: `Theme.lighting`); Enter and Space close. A remote's arrows go along
  * the tabs past it, its tab closing with Delete or its menu. */
final class TabClose(val glyph: MaterialIconView, row: Container, label: Val[String], lighting: Val[Lighting],
                     close: () => Unit) extends Container {
  // 0 at rest, 1 under a hovering pointer, 2 pressed
  private val state: Var[Int] = Var(0)
  // its plate, and the bar it is centred in, as its tabs' look gives them (`TabBar.defaults.look`), read as it is made
  private val plate = TabBar.defaults.look().closePlate

  size.width @= plate
  size.height @= plate
  radius @= plate / 2.0
  position.left := row.position.left() + glyph.position.left() + (glyph.size.width() - plate) / 2.0
  position.top @= (TabBar.defaults.look().height - plate) / 2.0
  focusable @= !Platform.remoteNavigation()
  semantics := Semantics.button(Words.close + " " + label())
  Focus.decorate(this, ground = () => if (state() > 0) Theme.controlLit() else Color.Clear)
  glyph.color := (if (focusShown()) FocusLook.inkOf(Theme.text()) else if (state() > 0) Theme.text() else Theme.muted())
  event.key.down.attach { k =>
    if ((k.key == Key.Enter || k.key == Key.Space) && !Platform.keyRepeat()) close()
  }

  override def keepsKey(key: Key): Boolean = key == Key.Enter || key == Key.Space || super.keepsKey(key)

  /** Whether `x`, `y` (the window's) is in its target (`TabClose.across` square, round the glyph). */
  def holds(x: Double, y: Double): Boolean = TabClose.holds(glyph, absoluteTop - position.top(), x, y)

  /** The pointer moved over the tab, pressed, let go, or went off it: its plate as that leaves it. */
  def moved(e: PointerEvent): Unit = if (state() != 2) state @= lit(e)
  def pressed(e: PointerEvent): Unit = if (e.button == PointerEvent.PrimaryButton && holds(e.x, e.y)) state @= 2
  def released(e: PointerEvent): Unit = state @= lit(e)
  def left(): Unit = state @= 0

  // lit by a hovering pointer over it, where the lighting lets one light anything
  private def lit(e: PointerEvent): Int = if (!e.finger && lighting().hover && holds(e.x, e.y)) 1 else 0

  override def kind: String = "TabClose"
}

object TabClose {
  /** How far across the target is: 24 with a fine pointer, 44 (a fingertip) without one. */
  def across: Double = if (Platform.pointerSupport()) 24.0 else 44.0
  /** How far across what is drawn is, its plate and its ring: 20, within the gap before the glyph, so a target of 24
    * or 44 draws over no words (under the app's density, `TabBarLook.closePlate`). */
  val plate: Double = 20.0

  /** Whether `x`, `y` (the window's) is in the target round `glyph` on a tab whose top is `top`, made or not. */
  def holds(glyph: Component, top: Double, x: Double, y: Double): Boolean = {
    val half = across / 2.0
    val cx = glyph.absoluteLeft + glyph.size.width() / 2.0
    val cy = top + TabBar.defaults.look().height / 2.0
    x >= cx - half && x < cx + half && y >= cy - half && y < cy + half
  }
}
