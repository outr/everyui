package everyui

import everyui.component.{Button, Container, TextView}
import everyui.i18n.Words
import everyui.layout.VerticalLayout
import everyui.theme.Theme

/** What a window whose content threw as it was made shows by default (`Window.showRunFailed`): what its `run` made
  * before it threw taken away, then, on the window's surface, that it could not open, the error's message and Close,
  * which closes it as its own close button does. */
private[everyui] object WindowFailed {
  def show(w: Window, t: Throwable): Unit = w.within {
    val root = w.root
    root.children.clear()
    val message = Option(t.getMessage).filter(_.nonEmpty).getOrElse(t.getClass.getName)
    val ground = new Container {
      size.width := root.size.width()
      size.height := root.size.height()
      backgroundColor := Theme.background()
    }
    val card = new Container {
      position.left @= 48.0
      position.top @= 48.0
      size.width @= 520.0
      padding @= 24.0
      radius @= 12.0
      backgroundColor := Theme.surface()
      layout @= Some(VerticalLayout(12.0))
      children ++= List(
        TextView(Words("window.failed"), 24.0),
        TextView(message, 14.0, Theme.muted()),
        new Button(Words("close"), () => w.close()))
    }
    root.children ++= List(ground, card)
  }
}
