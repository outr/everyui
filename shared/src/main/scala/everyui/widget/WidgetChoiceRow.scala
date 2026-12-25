package everyui.widget

import everyui.Color
import everyui.component.{Component, Container, MaterialIconView, TextView}
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.list.ListRow
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** One of a widget's choices in its configure screen, where they have pictures or only one may be chosen: a box, or a
  * radio button where it is one of a set (`single`), then its picture and its label, the whole of it one press. `chosen`
  * is read reactively, and `press` says it was pressed. */
private[widget] class WidgetChoiceRow(choice: WidgetChoice, single: Boolean, chosen: => Boolean, press: () => Unit,
                                      width: Double) extends Container {
  private val inset: Double = Theme.density().of(6.0)
  private val glyph: Double = Theme.density().of(20.0)
  private val side: Double = Theme.density().of(36.0)
  private val on: MaterialIcon = if (single) MaterialIcon.RadioButtonChecked else Icons.checked()
  private val off: MaterialIcon = if (single) MaterialIcon.RadioButtonUnchecked else Icons.unchecked()
  private val faceAt: Double = inset * 3.0 + glyph
  private val wordsAt: Double = if (choice.picture.isEmpty) faceAt else faceAt + side + inset * 2.0

  private val mark = new MaterialIconView(off, glyph)
  mark.icon := (if (chosen) on else off)
  mark.color := (if (chosen) Theme.accent() else Theme.muted())
  mark.readerHidden @= true
  private val face: Option[Component] = choice.picture.map(p => WidgetPictureView(p, side))
  private val words = new TextView
  words.content @= choice.label
  words.font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
  words.color := Theme.text()
  words.maxWidth @= width - wordsAt - inset

  size.width @= width
  size.height := math.max(Theme.density().of(if (face.isEmpty) 36.0 else 48.0), words.size.height() + inset * 2.0)
  // in the middle of its height, from its start
  private def placed(c: Component, start: Double): Unit = {
    c.position.left := ListRow.along(start, c.size.width(), width)
    c.position.top := (size.height() - c.size.height()) / 2.0
  }
  placed(mark, inset)
  face.foreach(f => placed(f, faceAt))
  placed(words, wordsAt)
  children += mark
  face.foreach(f => children += f)
  children += words

  focusable @= true
  semantics := (if (single) Semantics("radio", label = choice.label, checked = Some(chosen))
    else Semantics.checkbox(choice.label, chosen))
  radius @= Theme.shape().of(6.0)
  backgroundColor := (if (focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Color.Clear)
    else if (event.pointer.over()) Theme.controlLit() else Color.Clear)
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else 0.0)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := FocusLook.ringOf(Theme.accent())
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    press()
  }
}
