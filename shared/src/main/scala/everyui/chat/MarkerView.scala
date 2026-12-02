package everyui.chat

import everyui.component.{Container, TextView}
import everyui.component.types.TextDirection
import everyui.theme.Theme
import reactify.*

/** A note between the rest of the transcript, `width` wide: its words centred and quiet, on a faint pill. */
class MarkerView(marker: ChatEntry.Marker, width: => Double) extends Container {
  // the room of the transcript it is in, its pill's too (`Transcript.defaults.look`), read as it is made
  private val rowsLook: TranscriptLook = Transcript.defaults.look()
  private val words: TextView = new TextView {
    content := marker.text()
    direction @= TextDirection.Auto
    font.size @= Theme.typeScale().size(Theme.typeScale().caption, 11.5)
    color := Theme.muted()
    maxWidth := math.max(40.0, width - rowsLook.side * 2.0 - rowsLook.markerPadX * 2.0)
  }
  private val pill: Container = new Container {
    size.width := words.size.width() + rowsLook.markerPadX * 2.0
    size.height := words.size.height() + rowsLook.markerPadY * 2.0
    radius := size.height() / 2.0
    backgroundColor := Theme.control().withAlpha(0.6)
    children += words
  }
  words.position.left @= rowsLook.markerPadX
  words.position.top @= rowsLook.markerPadY
  pill.position.left := (width - pill.size.width()) / 2.0
  pill.position.top @= rowsLook.groupGap
  size.width := width
  size.height := pill.size.height() + rowsLook.groupGap * 2.0
  children += pill

  override def kind: String = "MarkerView(" + marker.id + ")"
}
