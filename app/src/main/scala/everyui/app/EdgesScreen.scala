package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, Column, Component, Container, Modal, TextInput, TextView, Treatment}
import everyui.net.URLPath
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{Color, Gradient}
import reactify.*

/** One of the edges demo's screens (`EdgesDemo`), at `/name`: over the picture (`pictured`) or none, treated as
  * `washes` says, and on a colour of its own (`own`) where it covers what is behind it, as a player does. */
class EdgesScreen(name: String, pictured: Boolean, washes: List[Gradient], own: Option[Color],
                  next: () => Unit) extends UIScreen {
  override def manager: ScreenManager = EdgesDemo
  override def title: String = name
  override def path: URLPath = URLPath("/" + name)

  background @= Some(if (pictured) "/images/poster.jpg" else "")
  treatment @= Treatment(0.0, -0.3, washes)

  private val on = new Button("Next", next)

  override def defaultFocus(): Component = on

  override def createUI(): Task[Unit] = Task {
    own.foreach(c => container.backgroundColor @= c)
    val ink = if (own.nonEmpty || pictured) Color.White else Theme.text()
    val said = TextView("", 14.0, ink)
    said.content := "screen " + math.round(container.size.width()).toString + "x" +
      math.round(container.size.height()).toString
    val column = Column(spacing = 16.0)(TextView(name, 28.0, ink), said, new TextInput("A field, for the keyboard"),
      new Button("Dialog", () => ask()), on)
    column.position.left @= 24.0
    column.position.top @= 24.0
    // a line along the screen's foot, and a box run past its edge, which is cut there as ever
    val foot = new Container {
      size.width := container.size.width()
      size.height @= 2.0
      position.top := container.size.height() - 2.0
      backgroundColor @= Color.fromHex("#4fc3f7")
    }
    val cut = new Container {
      size.width @= 80.0
      size.height @= 80.0
      position.left := container.size.width() - 120.0
      position.top := container.size.height() - 40.0
      backgroundColor @= Color.fromHex("#ff7043")
    }
    container.children ++= List(column, foot, cut)
  }

  private def ask(): Unit = {
    val close = new Button("Close", () => Modal.close())
    val panel = new Container {
      size.width @= 260.0
      size.height @= 120.0
      backgroundColor := Theme.surface()
    }
    close.position.left @= 24.0
    close.position.top @= 36.0
    panel.children += close
    Modal.show(panel, close)
    Platform.log("edges: dialog up")
  }
}
