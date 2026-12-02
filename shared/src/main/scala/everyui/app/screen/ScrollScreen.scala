package everyui.app.screen

import everyui.async.Task
import everyui.component.{Container, ScrollContainer}
import everyui.layout.VerticalLayout
import everyui.theme.Theme
import reactify.*

/** A screen whose `body` stacks whatever it shows, `inset` pixels in from the edges, and scrolls when there is more
  * than fits. `heading` is what an app bar says while it shows. */
trait ScrollScreen extends UIScreen {
  def heading: Val[String] = Val(title)
  protected def inset: Double = Theme.density().of(16.0)

  protected val scroll: ScrollContainer = new ScrollContainer
  protected val body: Container = new Container {
    size.height := contentHeight
  }

  override protected def init(): Task[Unit] = super.init().flatMap { _ =>
    // its inset, read once as it is made, not in the bindings below
    val room = inset
    body.position.left @= room
    body.position.top @= room
    scroll.size.width := container.size.width
    scroll.size.height := container.size.height
    body.size.width := scroll.size.width() - room * 2.0
    // the width first: a column given its layout before its width follows its widest child
    body.layout @= Some(VerticalLayout(Theme.density().of(16.0)))
    scroll.content.size.height := body.contentHeight + room * 2.0
    scroll.content.children += body
    container.children += scroll
    Task.unit
  }
}
