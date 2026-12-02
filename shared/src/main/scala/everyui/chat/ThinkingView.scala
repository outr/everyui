package everyui.chat

import everyui.component.{Container, MaterialIconView, Row, TextView}
import everyui.component.types.{TextDirection, WhiteSpace}
import everyui.font.MaterialIcon
import everyui.kit.Spinner
import everyui.list.ListRow
import everyui.theme.Theme
import reactify.*

/** An agent's reasoning in the transcript, `width` wide: one quiet line saying how long it has been thinking (live,
  * from `now`) or how long it thought, which a click (or Enter, from the transcript) opens onto the words themselves. */
class ThinkingView(t: ChatEntry.Thinking, width: => Double, now: Val[Long]) extends Container {
  // the sizes it is drawn at, a tool call's, and the room of the transcript it is in
  // (`ActivityView.defaults.look`), read as it is made
  private val activityLook: ActivityViewLook = ActivityView.defaults.look()
  private def rowsLook: TranscriptLook = activityLook.rows
  private val widest: Val[Double] = own(Val(rowsLook.widest(width)))

  private val spinner: Spinner = new Spinner(activityLook.spinner, () => Theme.muted())
  spinner.visible := t.done().isEmpty
  private val glyph: MaterialIconView = new MaterialIconView(MaterialIcon.Psychology, activityLook.mark)
  glyph.color := Theme.muted()
  glyph.visible := t.done().nonEmpty
  private val mark: Container = new Container {
    size.width @= activityLook.mark
    size.height @= activityLook.mark
    children ++= List(spinner, glyph)
  }
  spinner.position.left @= (activityLook.mark - activityLook.spinner) / 2.0
  spinner.position.top @= (activityLook.mark - activityLook.spinner) / 2.0
  private val label: TextView = new TextView {
    content := (t.done() match {
      case Some(took) => ChatWords.thoughtFor(ChatTime.span(took))
      case None => ChatWords.thinking + " · " + ChatTime.span(now() - t.started)
    })
    font.size @= activityLook.summaryPoints
    color := Theme.muted()
  }
  private val chevron: MaterialIconView = new MaterialIconView(activityLook.expand, activityLook.chevron)
  chevron.icon := (if (t.expanded()) activityLook.collapse else activityLook.expand)
  chevron.color := Theme.muted()
  private val line: Container = Row(activityLook.gap, middle = true)(mark, label, chevron)

  private val words: TextView = new TextView {
    content := t.text()
    font.size @= activityLook.wordsPoints
    whiteSpace @= WhiteSpace.PreWrap
    direction @= TextDirection.Auto
    wrapAnywhere @= true
    color := Theme.muted()
    visible := t.expanded()
  }
  words.size.width := widest() - rowsLook.padX * 2.0

  private val box: Container = new Container {
    size.width := (if (t.expanded()) widest() else math.min(widest(), line.size.width() + rowsLook.padX * 2.0))
    size.height := line.size.height() + activityLook.padY * 2.0 +
      (if (t.expanded()) words.size.height() + activityLook.gap else 0.0)
    radius @= activityLook.corner
    borderWidth @= 1.0
    borderColor := Theme.border()
    cursor @= "pointer"
    children ++= List(line, words)
  }
  line.position.left := ListRow.along(rowsLook.padX, line.size.width(), box.size.width())
  line.position.top @= activityLook.padY
  words.position.left := ListRow.along(rowsLook.padX, words.size.width(), box.size.width())
  words.position.top := line.size.height() + activityLook.padY * 2.0
  box.event.click.attach { e =>
    e.consume()
    t.expanded @= !t.expanded()
  }

  box.position.left := ListRow.along(rowsLook.indent(width), box.size.width(), width)
  box.position.top @= rowsLook.lineGap + activityLook.rowGap
  size.width := width
  size.height := box.size.height() + rowsLook.lineGap * 2.0 + activityLook.rowGap
  children += box

  override def kind: String = "ThinkingView(" + t.id + ")"
}
