package everyui.chat

import everyui.Color
import everyui.component.{Container, MaterialIconView, TextView}
import everyui.component.types.{FontWeight, Semantics}
import everyui.font.MaterialIcon
import everyui.list.ListRow
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** The way back down a `Transcript` scrolled up: a small round button with a down arrow, which the transcript keeps in
  * its bottom end corner, clear of the middle where the newest entry's buttons are. While entries have arrived below,
  * a small badge on its top end corner says how many. It is read out, and named by its tooltip, as "Jump to latest",
  * with how many are new after it ("Jump to latest, 3 new"). */
class JumpButton(unseen: Val[Int], press: () => Unit) extends Container {
  /** What it is read out as, and its tooltip. */
  val label: Val[String] = own(Val(if (unseen() > 0) ChatWords.jumpToLatest + ", " + ChatWords.newCount(unseen())
    else ChatWords.jumpToLatest))
  // its sizes (`Theme.density`), its words' points (`Theme.typeScale`), read as it is made
  private val across: Double = Theme.density().of(JumpButton.diameter)
  private val glyph: Double = Theme.density().of(JumpButton.icon)
  private val badgeSize: Double = Theme.density().of(JumpButton.badge)
  private val badgePad: Double = Theme.density().of(4.0)

  private val arrow: MaterialIconView = new MaterialIconView(MaterialIcon.ArrowDownward, glyph)
  arrow.position.left @= (across - glyph) / 2.0
  arrow.position.top @= (across - glyph) / 2.0
  arrow.color := (if (focusShown()) FocusLook.inkOf(Theme.accent()) else if (event.pointer.over()) Theme.accent()
    else Theme.text())

  private val count: TextView = new TextView {
    content := (if (unseen() > 99) "99+" else unseen().toString)
    font.size @= Theme.typeScale().size(Theme.typeScale().caption, 10.5)
    font.weight @= FontWeight.SemiBold
    color := Theme.onAccent()
  }
  /** How many have arrived below, on the corner: shown while there are any. */
  val badge: Container = new Container {
    size.width := math.max(badgeSize, count.size.width() + badgePad * 2.0)
    size.height @= badgeSize
    radius @= badgeSize / 2.0
    backgroundColor := Theme.accent()
    visible := unseen() > 0
    children += count
  }
  count.position.left := (badge.size.width() - count.size.width()) / 2.0
  count.position.top := (badgeSize - count.size.height()) / 2.0
  // over the corner, a little out past it, mirrored right to left
  badge.position.left := ListRow.along(across - badge.size.width() + badgePad, badge.size.width(), across)
  badge.position.top @= -badgePad
  clipsToBox @= Some(false)

  size.width @= across
  size.height @= across
  radius @= across / 2.0
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit())
    else if (event.pointer.over()) Theme.controlLit() else Theme.raised())
  // (its focus is its fill: the look's ring is drawn as well only where the look gives one)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset)
    FocusLook.ringOutside(this, () => focusShown() && Theme.focusLook().ring.nonEmpty,
      () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(1.0))
  borderWidth := (if (focusShown() && Theme.focusLook().ring.nonEmpty && FocusLook.onEdge(this)) FocusLook.widthOf(1.0) else 1.0)
  borderColor := (if (focusShown() && Theme.focusLook().ring.nonEmpty && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent())
    else Theme.border())
  // its own shadow, or the look's glow while ringed where the app's focus look has one (`FocusLook.glow`)
  shadow @= Some(Theme.elevation().of(everyui.Shadow(0.0, 2.0, 8.0, Color.Black.withAlpha(0.3))))
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown() && Theme.focusLook().ring.nonEmpty, shadow())
  focusable @= true
  cursor @= "pointer"
  tooltip := label()
  semantics := Semantics.button(label())
  tapSlop @= true
  children ++= List(arrow, badge)
  event.click.attach { e =>
    e.consume()
    press()
  }

  override def kind: String = "JumpButton"
}

object JumpButton {
  /** How big it is across, its arrow, and how tall the badge on its corner is. */
  val diameter: Double = 40.0
  val icon: Double = 20.0
  val badge: Double = 18.0
  /** How far it sits in from the transcript's end edge and its bottom. */
  val margin: Double = 12.0
}
