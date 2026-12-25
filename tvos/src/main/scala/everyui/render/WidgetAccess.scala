package everyui.render

import everyui.async.Task
import everyui.widget.{WidgetRequest, WidgetSetup, WidgetSize}

/** Home-screen widgets (`everyui.widget.Widgets`). An Apple TV has no home-screen widgets (an iPhone's come
  * with the Swift emitter), so none are placed and the rest does nothing. */
object WidgetAccess {
  def refresh(kind: String): Unit = ()

  def refreshAll(): Unit = ()

  def placed(kind: String): Vector[WidgetRequest] = Vector.empty

  def configure(id: Int): Unit = ()

  def canPin: Boolean = false

  def pin(kind: String, setup: WidgetSetup, size: WidgetSize): Task[Boolean] = Task.pure(false)
}
