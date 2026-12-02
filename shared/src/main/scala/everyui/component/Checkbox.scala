package everyui.component

import everyui.Color
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** A box that is checked or not, its label beside it and a note under it; a click, a tap or Enter flips it. The focus
  * on it is a ring in the accent, which shows on a dialog as well as on the page. A `compact` one is for a dense tool
  * window: 24 pixels tall, the box and the words smaller, as wide as its label unless given a `width`, the ring still
  * clear of the box and the words. */
class Checkbox(label: String, initial: Boolean = false, note: Option[String] = None, width: Double = Checkbox.width,
               compact: Boolean = false) extends Container {
  val checked: Var[Boolean] = own(Var(initial))
  /** The label's colour; bind it to mark a choice worth noticing. */
  val labelColor: Var[Color] = own(Var(Theme.text()))

  // its sizes (`Theme.density`) and its box's glyphs (`Icons`), read as it is made
  private val glyph: Double = Theme.density().of(if (compact) 16.0 else 20.0)
  private val line: Double = Theme.density().of(if (compact) 24.0 else 28.0)
  private val inset: Double = (line - glyph) / 2.0
  private val start: Double = glyph + inset * 2.0 + Theme.density().of(if (compact) 2.0 else 4.0)
  // the room after the words, for the ring
  private val after: Double = Theme.density().of(8.0)
  private val ticked: MaterialIcon = Icons.checked()
  private val unticked: MaterialIcon = Icons.unchecked()
  private val box = new MaterialIconView(unticked, glyph) {
    icon := (if (checked()) ticked else unticked)
    color := (if (checked()) Theme.accent() else Theme.muted())
    position.left @= inset
    position.top @= inset
  }
  private val title = new TextView {
    content @= label
    font.size @= (if (compact) Theme.typeScale().size(Theme.typeScale().small, 12.5)
      else Theme.typeScale().size(Theme.typeScale().body, 14.0))
    color := labelColor()
    position.left @= start
  }
  // the height of the label's one line, as it is drawn: its height, or a wrapped label's height over its lines
  private def firstLine: Double = {
    val h = title.size.height()
    h / math.max(1L, math.round(h / (title.font.size() * 1.33)))
  }
  // a label of one line centred on the box; a wrapped one with its first line there, the rest running down
  title.position.top := (line - firstLine) / 2.0
  private def titleBottom: Double = title.position.top() + title.size.height()
  private val detail = note.map { n =>
    val t = TextView.wrapped(n, width - start - after, Theme.typeScale().size(Theme.typeScale().caption,
      if (compact) 10.5 else 11.0), Theme.muted())
    t.position.left @= start
    val tuck = Theme.density().of(4.0)
    t.position.top := math.max(line - tuck, titleBottom)
    t
  }

  focusable @= true
  radius @= Theme.shape().of(if (compact) 4.0 else 6.0)
  semantics := Semantics.checkbox(label, checked())
  // a compact one given no width of its own is as wide as its label, with room for the ring past its end
  if (compact && width == Checkbox.width) size.width := start + title.size.width() + after
  else {
    size.width @= width
    // wrapped within its room, as the note is, rather than to the edge
    title.maxWidth @= width - start - after
  }
  // as tall as its label and its note, however many lines each takes
  size.height := (detail match {
    case Some(d) => d.position.top() + d.size.height() + after
    case None => math.max(line, titleBottom + title.position.top())
  })
  backgroundColor := (if (focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Color.Clear)
    else if (event.pointer.over()) Theme.controlLit() else Color.Clear)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(if (compact) 2.0 else 2.5))
  borderWidth := (if (focusShown() && !ringOut) FocusLook.widthOf(if (compact) 2.0 else 2.5) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := FocusLook.ringOf(Theme.accent())
  children ++= List(box, title)
  detail.foreach(d => children += d)
  tapSlop @= true
  event.click.attach { e =>
    e.consume()
    checked @= !checked()
  }
}

object Checkbox {
  /** How wide a checkbox is unless it says (a compact one is as wide as its label). */
  val width: Double = 400.0
}
