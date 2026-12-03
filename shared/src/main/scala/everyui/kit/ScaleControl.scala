package everyui.kit

import everyui.Color
import everyui.component.{Container, MaterialIconView, TextView}
import everyui.component.types.{SemanticRange, Semantics}
import everyui.event.KeyEvent
import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.list.ListRow
import everyui.theme.{FocusLook, Theme, UiScale}
import reactify.*

/** The size the app is drawn at (`UiScale`), turned down and up: −, the size as a percentage ("100%"), and +, a step at
  * a time through `UiScale.steps` (0.8 to 2.0 by tenths unless the app says). A click on − or + takes it a step, and
  * one on the percentage back to 100%; each end fades where the steps end.
  *
  * One stop for the focus, whose edge it lights: Left and Right step it (mirrored right to left, as the − and + are),
  * and - and + too; Enter, or OK on a remote, back to 100%; Up and Down move the focus on, so it sits in a column of
  * settings or a menu's panel. A screen reader hears it as a slider, `label` and the percentage.
  *
  * {{{
  *   settings.children += new ScaleControl(label = "Text size")
  * }}} */
class ScaleControl(label: String = "") extends Container {
  // how tall it is and how wide − and + are, how wide the percentage is, and its glyphs' size (`Theme.density`), read
  // as it is made
  private val tall: Double = Theme.density().of(ScaleControl.height)
  private val across: Double = Theme.density().of(ScaleControl.middle)
  private val glyphSize: Double = Theme.density().of(20.0)
  private val less = part(MaterialIcon.Remove, Words.smaller, () => UiScale.smaller(), () => UiScale.chosen() > UiScale.steps().min)
  private val more = part(MaterialIcon.Add, Words.larger, () => UiScale.larger(), () => UiScale.chosen() < UiScale.steps().max)
  private val middle = new Container {
    size.width @= across
    size.height @= tall
    radius @= Theme.shape().of(6.0)
    tooltip := Words.defaultSize
    backgroundColor := (if (event.pointer.over()) Theme.controlLit() else Color.Clear)
  }
  private val shown = TextView.bound(UiScale.percent(UiScale.chosen()),
    Theme.typeScale().size(Theme.typeScale().body, 14.0))
  shown.position.left := (across - shown.size.width()) / 2.0
  shown.position.top := (tall - shown.size.height()) / 2.0
  middle.children += shown
  middle.event.click.attach { e =>
    e.consume()
    UiScale.reset()
  }

  focusable @= true
  radius @= Theme.shape().corner(Theme.shape().button, 8.0)
  size.width @= Theme.density().of(ScaleControl.width)
  size.height @= tall
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.widthOf(2.0) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
  borderColor := (if (focusShown() && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent()) else Theme.edge())
  backgroundColor := (if (focusShown()) FocusLook.groundOf(Theme.controlLit(), Theme.raised()) else Theme.raised())
  semantics := Semantics.slider(label, SemanticRange(UiScale.chosen(), UiScale.steps().min, UiScale.steps().max,
    UiScale.percent(UiScale.chosen())))
  less.position.left := ListRow.along(0.0, tall, size.width())
  middle.position.left := ListRow.along(tall, across, size.width())
  more.position.left := ListRow.along(tall + across, tall, size.width())
  children ++= List(less, middle, more)
  // Enter, and OK on a remote, click it where it stands
  event.click.attach(_ => UiScale.reset())
  /** Its keys (`ScaleControl.keys`), to rebind, unbind or add to here alone. */
  lazy val keys: everyui.seam.Keys[ScaleControl] = ScaleControl.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysFor(e).foreach(f => f()))

  // − or +: its glyph, faded where `can` says it can go no further, with what it does as its tooltip
  private def part(glyph: MaterialIcon, tip: String, act: () => Unit, can: () => Boolean): Container = new Container {
    private val icon = new MaterialIconView(glyph, glyphSize)
    icon.position.left @= (tall - glyphSize) / 2.0
    icon.position.top @= (tall - glyphSize) / 2.0
    icon.color := (if (can()) Theme.text() else Theme.muted())
    icon.opacity := (if (can()) 1.0 else 0.5)
    size.width @= tall
    size.height @= tall
    radius @= Theme.shape().of(6.0)
    tooltip @= tip
    backgroundColor := (if (event.pointer.over() && can()) Theme.controlLit() else Color.Clear)
    children += icon
    tapSlop @= true
    event.click.attach { e =>
      e.consume()
      act()
    }
  }

  override def kind: String = "ScaleControl"
}

object ScaleControl {
  private def command(id: String, word: String, chords: String*)(run: () => Unit): everyui.seam.KeyCommand[ScaleControl] =
    new everyui.seam.KeyCommand[ScaleControl](id, () => Words(word), chords.toList.map(everyui.keymap.Chord.parse),
      _ => Some(run))

  /** Every scale control's keys (`everyui.seam.Keys`): the arrow the words run towards, + and = (+ unshifted) a step
    * larger ("scale.larger"), the other arrow and - a step smaller ("scale.smaller"), Shift held or not. */
  val keys: everyui.seam.Keys[ScaleControl] = everyui.seam.Keys[ScaleControl](
    command("scale.larger", "keys.zoomIn", "Onward", "Shift+Onward", "+", "Shift++", "=", "Shift+=")(() => UiScale.larger()),
    command("scale.smaller", "keys.zoomOut", "Backward", "Shift+Backward", "-", "Shift+-")(() => UiScale.smaller()))

  /** How tall it is, and how wide each of − and + is. */
  val height: Double = 36.0
  /** How wide the percentage is. */
  val middle: Double = 64.0
  val width: Double = height * 2.0 + middle
}
