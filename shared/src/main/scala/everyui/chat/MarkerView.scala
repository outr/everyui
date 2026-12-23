package everyui.chat

import everyui.component.{Container, TextView}
import everyui.component.types.TextDirection
import everyui.theme.Theme
import reactify.*

/** A note between the rest of the transcript, `width` wide: its words centred and quiet, on a faint pill. Words that
  * wrap sit in a rounded box instead, with a bubble's room about them (`TranscriptLook.padX`, `padY`) and its corners
  * no rounder than a one-line pill's, so the ends of its lines are not cut by a tall oval; it is a pill again as the
  * width lets the words fit on a line.
  *
  * Given the transcript's clock (`now`), a note with a time (`ChatEntry.Marker.time`) shows it after its words in
  * the same quiet style, joined by " · " ("Agent restarted while idle · 7:02 AM"), as a message's time is shown
  * (`ChatTime.relative`, dated unless the transcript names the days: `dated`), following the clock, and its exact
  * time in a tip; without either, its words alone, as before. */
class MarkerView(marker: ChatEntry.Marker, width: => Double, now: Option[Val[Long]] = None,
                 dated: Boolean = true) extends Container {
  // the room of the transcript it is in, its pill's too (`Transcript.defaults.look`), read as it is made
  private val rowsLook: TranscriptLook = Transcript.defaults.look()
  private def styled(t: TextView): Unit = {
    t.direction @= TextDirection.Auto
    t.font.size @= Theme.typeScale().size(Theme.typeScale().caption, 11.5)
    t.color := Theme.muted()
  }
  // the time it shows, where it is given one and the clock
  private val stamp: Option[Long] = if (now.isEmpty) None else marker.time
  // (kept to the room of the wider of the two boxes, so the room it is given never follows whether it wraps)
  private[chat] val words: TextView = new TextView {
    content := marker.text() + stamp.map(t => " \u00B7 " + ChatTime.relative(t, now.get(), dated)).getOrElse("")
    maxWidth := math.max(40.0, width - rowsLook.side * 2.0 - math.max(rowsLook.markerPadX, rowsLook.padX) * 2.0)
  }
  styled(words)
  stamp.foreach(t => words.tooltip @= everyui.util.Format.time(t))
  // one line drawn the same way, out of sight, which says how tall a line is
  private val one: TextView = new TextView {
    content @= "X"
    visible @= false
  }
  styled(one)
  /** Whether the words take more than one line. */
  private[chat] val wraps: Val[Boolean] = own(Val(one.size.height() > 0.0 && words.size.height() > one.size.height() + 0.5))
  private val padX: Val[Double] = own(Val(if (wraps()) rowsLook.padX else rowsLook.markerPadX))
  private val padY: Val[Double] = own(Val(if (wraps()) rowsLook.padY else rowsLook.markerPadY))
  private[chat] val pill: Container = new Container {
    size.width := words.size.width() + padX() * 2.0
    size.height := words.size.height() + padY() * 2.0
    // a one-line pill's ends, never a tall oval's
    radius := (if (wraps()) (one.size.height() + rowsLook.markerPadY * 2.0) / 2.0 else size.height() / 2.0)
    backgroundColor := Theme.control().withAlpha(0.6)
    children ++= List(one, words)
  }
  words.position.left := padX()
  words.position.top := padY()
  pill.position.left := (width - pill.size.width()) / 2.0
  pill.position.top @= rowsLook.groupGap
  size.width := width
  size.height := pill.size.height() + rowsLook.groupGap * 2.0
  children += pill

  override def kind: String = "MarkerView(" + marker.id + ")"
}
