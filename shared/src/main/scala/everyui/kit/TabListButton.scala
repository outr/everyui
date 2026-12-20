package everyui.kit

import everyui.Color
import everyui.component.*
import everyui.component.types.Semantics
import everyui.event.KeyEvent
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** The "▾" at a `TabBar`'s end listing every tab (`TabBar.overflowList`), as an editor's list of its open files: drawn
  * as the "+" is (`TabAdd`), a muted glyph brightening on a plate of its own under the pointer, lit while focused. A
  * click, a tap, Enter, OK and Space drop the list, made afresh by `items` each time (a sheet from the foot of the
  * screen for a finger where it is long, a panel in the middle on a television); so does Down where a keyboard drives
  * the app. Up and Down move through it, Escape closes it, the focus back here. `words` is its tooltip and what a
  * screen reader calls it. */
class TabListButton(words: Var[String], items: () => List[MenuItem]) extends Container {
  // the sizes it is drawn at, its bar's (`TabBar.defaults.look`), read as it is made
  private val listLook: TabBarLook = TabBar.defaults.look()
  private def lit: Boolean = event.pointer.over()
  private val plate = new Container {
    size.width @= listLook.addPlate
    size.height @= listLook.addPlate
    radius @= listLook.addPlate / 2.0
    position.left @= (listLook.addWidth - listLook.addPlate) / 2.0
    position.top @= (listLook.height - listLook.addPlate) / 2.0
    backgroundColor := (if (lit) Theme.controlLit() else Color.Clear)
  }
  val icon: MaterialIconView = new MaterialIconView(Icons.expand(), listLook.addGlyph) {
    position.left @= (listLook.addWidth - listLook.addGlyph) / 2.0
    position.top @= (listLook.height - listLook.addGlyph) / 2.0
    color := (if (TabListButton.this.focusShown()) FocusLook.inkOf(Theme.text()) else if (lit) Theme.text()
      else Theme.muted())
  }

  focusable @= true
  size.width @= listLook.addWidth
  size.height @= listLook.height
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
  tooltip := words()
  semantics := Semantics.button(words())
  // the room around it a finger may land in, on a touch screen
  tapSlop @= true
  children ++= List(plate, icon)
  event.click.attach { e =>
    e.consume()
    open()
  }
  /** Its keys (`TabListButton.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[TabListButton] = TabListButton.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))

  /** The list, dropped from it (a panel in the middle of the screen on a television), where there are tabs. */
  def open(): Unit = {
    val list = items()
    if (list.nonEmpty) {
      if (Platform.remoteNavigation()) Menu.show(list, words()) else Menu.below(this, list)
    }
  }

  override def kind: String = "TabListButton"
}

object TabListButton {
  // the list dropped, once for a key held down
  private def opening(t: TabListButton): Option[() => Unit] = Some(() => if (!Platform.keyRepeat()) t.open())

  /** Every "▾"'s keys (`everyui.seam.Keys`): Space drops the list ("tabs.list"), and so does Down where the keys are a
    * keyboard's ("tabs.listDown"; with a remote Down moves on as ever). */
  val keys: Keys[TabListButton] = Keys[TabListButton](
    new KeyCommand[TabListButton]("tabs.list", () => Words("keys.menu"), List(Chord("Space")), opening),
    new KeyCommand[TabListButton]("tabs.listDown", () => Words("keys.menu"), List(Chord("ArrowDown")), opening,
      () => !Platform.remoteNavigation()))
}
