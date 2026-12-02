package everyui.date

import everyui.Color
import everyui.component.types.Semantics
import everyui.component.{Container, TextView}
import everyui.event.KeyEvent
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One year on a calendar's grid of years, the `index`th of the page: a pill, filled for the year shown, ringed for
  * this year and while it has the focus; muted and doing nothing outside the calendar's `min` and `max`. Only the year
  * the focus is on takes it, and the keys move it (`Calendar.yearKey`); a click, a tap or OK chooses it. */
class CalendarYear(calendar: Calendar, index: Int, cellWidth: Double, cellHeight: Double) extends Container {
  /** The year it shows. */
  val year: Val[Int] = own(Val(calendar.yearsFrom() + index))
  private val allowed: Val[Boolean] = own(Val(calendar.min.forall(_.year <= year()) && calendar.max.forall(_.year >= year())))
  private val current: Val[Boolean] = own(Val(year() == calendar.active().year))
  // whether its focus is drawn, as the calendar's lighting says (by default where the keys moved it, or a remote)
  private val cursorLit: Val[Boolean] = own(Val(calendar.lighting().lit(focused(), focusShown())))
  private val lit: Val[Boolean] =
    own(Val(allowed() && (cursorLit() || (calendar.lighting().hover && event.pointer.hover()))))
  private val pill = new Container
  private val words = new TextView

  size.width @= cellWidth
  size.height @= cellHeight
  focusable := calendar.choosingYear() && year() == calendar.activeYear()
  disabled := !allowed()
  semantics := Semantics("gridcell", label = year().toString + (if (current()) ", " + DateWords.selected else ""))

  pill.size.width @= math.min(cellWidth - calendar.yearGap, calendar.points * 5.2)
  pill.size.height @= math.min(cellHeight - calendar.yearGap, calendar.points * 2.6)
  pill.radius := pill.size.height() / 2.0
  pill.position.left := (cellWidth - pill.size.width()) / 2.0
  pill.position.top := (cellHeight - pill.size.height()) / 2.0
  pill.backgroundColor := (if (current()) Theme.accent()
    else if (allowed() && cursorLit()) FocusLook.groundOf(Theme.controlLit(),
      if (calendar.lighting().hover && event.pointer.hover()) Theme.controlLit() else Color.Clear)
    else if (lit()) Theme.controlLit() else Color.Clear)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val pillRingOut: Boolean = FocusLook.offset && FocusLook.ringOutside(pill, () => cursorLit(),
    () => FocusLook.ringOf(if (current()) Theme.text() else Theme.accent()), () => FocusLook.widthOf(2.5))
  pill.borderWidth :=
    (if (cursorLit() && !pillRingOut) FocusLook.widthOf(2.5) else if (year() == calendar.today.year) 1.0 else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(pill, () => cursorLit())
  pill.borderColor :=
    (if (cursorLit() && !pillRingOut) FocusLook.ringOf(if (current()) Theme.text() else Theme.accent())
      else Theme.accent())

  words.content := year().toString
  words.font.size @= calendar.points
  words.color := (if (!allowed()) Theme.muted().withAlpha(0.6) else if (current()) Theme.onAccent() else Theme.text())
  words.position.center := cellWidth / 2.0
  words.position.middle := cellHeight / 2.0

  children ++= List(pill, words)

  event.click.attach { e =>
    e.consume()
    if (allowed()) calendar.pickYear(year())
  }
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysFor(e).foreach(f => f()))

  // its calendar's keys (`Calendar.keys`)
  override def keysFor(e: KeyEvent): Option[() => Unit] = calendar.keysOn(e, year = true)
  override def keysListed: List[everyui.keymap.Command] = calendar.keysListedOn(year = true)

  override def kind: String = "CalendarYear(" + year().toString + ")"
}
