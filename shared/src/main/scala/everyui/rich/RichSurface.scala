package everyui.rich

import everyui.PlatformKind
import everyui.component.Component
import everyui.render.{Nodes, Platform}

/** The platform's editing surface for a rich document (`Nodes.richEditor`), in the focus layer as a field is: focused
  * by a click, typed into, and given the platform's focus with the caret where the editor last had it. */
class RichSurface(caret: () => RichRange) extends Component(Nodes.richEditor()) {
  focusable @= true
  clickFocus @= true
  override def takesTyping: Boolean = true

  // (and given up as the focus goes: a phone puts its keyboard away. A browser has moved its own focus by then)
  focused.attach(f => if (f) node.focusRich(caret()) else node.focusInput(false))
  node.onInputFocus(() => focus())
  // a tap on it gives it the focus, where the platform leaves that to the app (an iPhone's and an iPad's, whose editor
  // takes no touch of its own until it has the keyboard); a browser's has it by then
  if (Platform.kind == PlatformKind.IOS) event.click.attach(_ => if (focused()) refocus())

  override private[everyui] def refocus(): Unit = node.focusRich(caret())

  override def kind: String = "RichSurface"
}
