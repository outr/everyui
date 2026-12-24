package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, TextView}
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import everyui.update.SelfUpdate
import reactify.*

/** The demo of an app that updates itself (SelfUpdateDemo): the version running, whether this copy may update itself, how
  * far an update is, what the last one came to, and a button for each thing an app asks. */
class SelfUpdateScreen extends UIScreen {
  override def manager: ScreenManager = SelfUpdateDemo
  override def title: String = "An app that updates itself"
  override def path: URLPath = path"/selfupdate"

  private val support: Var[String] = Var("")
  private val outcome: Var[String] = Var("")
  private val said: Var[String] = Var("")
  private val busy: Var[String] = Var("Not busy")
  private var letGo: Option[() => Unit] = None

  private val offer = new Button("Offer the update", () => said @= SelfUpdateDemo.offer(), ButtonStyle.Filled)

  override def defaultFocus(): Component = offer

  /** Busy until `release`. */
  def hold(): Unit = if (letGo.isEmpty) {
    letGo = Some(SelfUpdate.hold())
    busy @= "Busy: an update waits"
  }

  private def release(): Unit = {
    letGo.foreach(f => f())
    letGo = None
    busy @= "Not busy"
  }

  override def createUI(): Task[Unit] = Task {
    val width = math.min(720.0, ui.size.width() - 32.0)
    container.children += Column(12.0, padding = 16.0)(
      TextView("An app that updates itself", 22.0),
      TextView("Version " + Platform.buildId(), 14.0, Theme.muted()),
      line(support, width),
      TextView.paragraph(SelfUpdate.state().toString, width, 14.0),
      line(outcome, width), line(busy, width), line(said, width),
      offer,
      new Button("Let it install apps", () => SelfUpdate.askLeave().map { s =>
        said @= "Came back: " + s.toString
        read()
      }.start()),
      new Button("Install it now", () => said @= (if (SelfUpdate.install()) "Installing" else "There is none")),
      new Button("Give it up", () => SelfUpdate.cancel()),
      new Button("Busy, or not", () => if (letGo.isEmpty) hold() else release()),
      new Button("Read again", () => read()),
      new Button("Forget what became of it", () => {
        SelfUpdate.read()
        read()
      }))
  }

  private def line(text: Var[String], width: Double): TextView = TextView.paragraph(text(), width, 14.0)

  private def read(): Unit = {
    support @= SelfUpdate.support.toString
    outcome @= (SelfUpdate.updated.map(u => "Updated from " + u.fromName + " (" + u.fromCode.toString + ") to " +
      u.toName + " (" + u.toCode.toString + ")" + (if (u.asked) ", as asked" else "")).toList :::
      SelfUpdate.failure.map(f => "Failed: " + f.toString).toList).mkString("; ")
    Platform.log("example update: " + support.get + "; " + outcome.get)
  }

  override protected def activate(): Task[Unit] = super.activate().map(_ => read())
}
