package everyui.app.screen

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.theme.{FocusLook, Theme}
import everyui.component.types.Semantics
import reactify.*

/** A screen's name in an app bar: the shown one is lit; a click, a tap or Enter shows it. */
class Tab(label: String, screen: Screen, manager: ScreenManager) extends Container {
  // its room about the name (`Theme.density`), read as it is made
  private val padX = Theme.density().of(12.0)
  private val padY = Theme.density().of(6.0)
  private val text = new TextView {
    content @= label
    font.size @= Theme.typeScale().size(Theme.typeScale().body, 14.0)
    color := (if (manager.active().exists(_ eq screen)) Theme.accentText() else Theme.text())
    position.left @= padX
    position.top @= padY
  }
  focusable @= true
  radius @= Theme.shape().corner(Theme.shape().button, 6.0)
  // a tab, chosen while its screen shows
  semantics := Semantics("tab", label = label, selected = Some(manager.active().exists(_ eq screen)))
  size.width := text.size.width + padX * 2.0
  size.height := text.size.height + padY * 2.0
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.raised())
    else if (event.pointer.over()) Theme.raised() else Color.Clear)
  children += text
  event.click.attach(_ => manager.show(screen).startUnit())
}
