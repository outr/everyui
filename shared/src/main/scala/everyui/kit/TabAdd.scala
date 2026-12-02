package everyui.kit

import everyui.Color
import everyui.component.*
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.i18n.Words
import everyui.keymap.Chord
import everyui.seam.{KeyCommand, Keys}
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** The "+" after a `TabBar`'s last tab (`TabBar.addMenu`), as a browser's new-tab button: a muted glyph, as a tab's
  * close button is, that brightens on a plate of its own under the pointer, and lit as a tab is while focused. A click,
  * a tap, Enter, OK and Space drop its menu, made afresh by `items` each time; so does Down where a keyboard drives the
  * app (a remote's Down goes on into what the tabs show, as it does from a tab). `words` is its tooltip and what a
  * screen reader calls it. */
class TabAdd(words: Var[String], items: () => List[MenuItem]) extends Container {
  // the sizes it is drawn at, its bar's (`TabBar.defaults.look`), read as it is made
  private val addLook: TabBarLook = TabBar.defaults.look()
  private def lit: Boolean = event.pointer.over()
  private val plate = new Container {
    size.width @= addLook.addPlate
    size.height @= addLook.addPlate
    radius @= addLook.addPlate / 2.0
    position.left @= (addLook.addWidth - addLook.addPlate) / 2.0
    position.top @= (addLook.height - addLook.addPlate) / 2.0
    backgroundColor := (if (lit) Theme.controlLit() else Color.Clear)
  }
  val icon: MaterialIconView = new MaterialIconView(Icons.add(), addLook.addGlyph) {
    position.left @= (addLook.addWidth - addLook.addGlyph) / 2.0
    position.top @= (addLook.height - addLook.addGlyph) / 2.0
    color := (if (TabAdd.this.focusShown()) FocusLook.inkOf(Theme.text()) else if (lit) Theme.text() else Theme.muted())
  }

  focusable @= true
  size.width @= addLook.addWidth
  size.height @= addLook.height
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
  tooltip := words()
  // a glyph says nothing to a screen reader: what it does does
  semantics := Semantics.button(words())
  // the room around it a finger may land in, on a touch screen
  tapSlop @= true
  children ++= List(plate, icon)
  event.click.attach { e =>
    e.consume()
    open()
  }
  /** Its keys (`TabAdd.keys`), to rebind, unbind or add to here alone. */
  val keys: Keys[TabAdd] = TabAdd.keys.derive()
  override def keysFor(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  override def keysListed: List[everyui.keymap.Command] = keys.listed(this)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(k => keysFor(k).foreach(f => f()))

  /** Its menu, dropped from it (a panel in the middle of the screen on a television), where it has entries. */
  def open(): Unit = {
    val list = items()
    if (list.nonEmpty) {
      if (Platform.remoteNavigation()) Menu.show(list, words()) else Menu.below(this, list)
    }
  }

  override def kind: String = "TabAdd"
}

object TabAdd {
  // its menu dropped, once for a key held down
  private def opening(t: TabAdd): Option[() => Unit] = Some(() => if (!Platform.keyRepeat()) t.open())

  /** Every "+"'s keys (`everyui.seam.Keys`): Space drops its menu ("tabs.add"), and so does Down where the keys are a
    * keyboard's ("tabs.addDown"; with a remote Down moves on as ever). */
  val keys: Keys[TabAdd] = Keys[TabAdd](
    new KeyCommand[TabAdd]("tabs.add", () => Words("keys.menu"), List(Chord("Space")), opening),
    new KeyCommand[TabAdd]("tabs.addDown", () => Words("keys.menu"), List(Chord("ArrowDown")), opening,
      () => !Platform.remoteNavigation()))

  /** How wide it is, beside the tabs, which are as tall as it. */
  val width: Double = 36.0
  /** The plate the pointer lights under the glyph, and the glyph. */
  val plate: Double = 28.0
  val glyph: Double = 18.0
}
