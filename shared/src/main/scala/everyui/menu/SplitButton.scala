package everyui.menu

import everyui.component.*
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.font.MaterialIcon
import everyui.layout.HorizontalLayout
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A button with its alternatives beside it: `main` does the usual thing, and the arrow next to it drops a [[Menu]] of
  * `alternatives` ("Commit", then "Commit and Push…" under the arrow). The two take the focus in turn; the menu also
  * opens on the menu key or OK held on the main button (a remote's long press), and on Down from either with a
  * keyboard.
  *
  * {{{
  *   val commit = new SplitButton("Commit", () => commit(), List(
  *     MenuItem("Commit and Push…", () => commitAndPush()),
  *     MenuItem("Amend", () => amend())), moreLabel = "More commit actions")
  * }}} */
class SplitButton(label: String, action: () => Unit, alternatives: => List[MenuItem], style: ButtonStyle = ButtonStyle.Tonal,
                  moreLabel: String = "",
                  points: Double = Theme.typeScale().size(Theme.typeScale().small, 13.0)) extends Container {
  val main: Button = new Button(label, action, style, points = points) {
    override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(e)
  }
  /** The arrow that drops the alternatives. */
  val more: Container = new Container {
    override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(e)
    private val icon = new MaterialIconView(MaterialIcon.ArrowDropDown, points * 1.6)
    focusable @= true
    tooltip @= moreLabel
    semantics @= Semantics.button(moreLabel)
    size.height := main.size.height()
    size.width := main.size.height() * 0.9
    radius := size.height() / 2.0
    backgroundColor := (if (focusShown())
      FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Theme.control())
      else if (event.pointer.over()) Theme.controlLit() else Theme.control())
    // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
    val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => focusShown(),
      () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
    borderWidth := (if (focusShown() && !ringOut) FocusLook.widthOf(2.5) else 0.0)
    // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
    if (FocusLook.glowing) FocusLook.glow(this, () => focusShown())
    borderColor := FocusLook.ringOf(Theme.accent())
    icon.color := Theme.text()
    icon.position.left := (size.width() - icon.size.width()) / 2.0
    icon.position.top := (size.height() - icon.size.height()) / 2.0
    children += icon
  }
  /** Whether it can be pressed, the arrow with it. */
  val enabled: Var[Boolean] = main.enabled

  layout @= Some(HorizontalLayout(Theme.density().of(2.0)))
  children ++= List(main, more)
  more.event.click.attach { e =>
    e.consume()
    open()
  }
  main.event.hold.attach(_ => open())
  /** This button's keys (`SplitButton.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[SplitButton] = SplitButton.keys.derive()
  private def keysOn(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // (a press given straight to either: through the focus layer, a command runs where `keysFor` finds it)
  List(main, more).foreach(_.event.key.down.attach(k => keysOn(k).foreach(f => f())))

  /** The alternatives, dropped from the button. */
  def open(): Unit = if (enabled()) Menu.below(this, alternatives)

  override def kind: String = "SplitButton(" + label + ")"
}

object SplitButton {
  /** Every split button's keys (`everyui.seam.Keys`), on either of its buttons: the menu key drops the alternatives
    * ("split.open"), and so does Down with a keyboard ("split.openDown"; with a remote Down moves on as ever, and OK
    * held opens it). */
  val keys: Keys[SplitButton] = Keys[SplitButton](
    new KeyCommand[SplitButton]("split.open", () => Words("keys.menu"), List(Chord("ContextMenu")),
      b => Some(() => b.open())),
    new KeyCommand[SplitButton]("split.openDown", () => Words("keys.menu"), List(Chord("ArrowDown")),
      b => Some(() => b.open()), () => !everyui.render.Platform.remoteNavigation()))

  /** The keys that drop the alternatives by default (`keys`): the menu key, and Down with a keyboard (with a remote
    * Down moves on as ever, and OK held opens it). */
  def opens(key: Key): Boolean =
    key == Key.ContextMenu || (key == Key.ArrowDown && !everyui.render.Platform.remoteNavigation())
}
