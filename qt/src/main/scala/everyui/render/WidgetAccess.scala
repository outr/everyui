package everyui.render

import everyui.async.Task
import everyui.widget.{WidgetRequest, WidgetSetup, WidgetSize}

/** Home-screen widgets (`everyui.widget.Widgets`). A desktop has no home screen whose widgets an app draws,
  * so none are placed and the rest does nothing. */
object WidgetAccess {
  def refresh(kind: String): Unit = ()

  def refreshAll(): Unit = ()

  def placed(kind: String): Vector[WidgetRequest] = Vector.empty

  def configure(id: Int): Unit = ()

  def canPin: Boolean = false

  def pin(kind: String, setup: WidgetSetup, size: WidgetSize): Task[Boolean] = Task.pure(false)
}
