package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, Component, ScrollContainer}
import everyui.layout.HorizontalLayout
import everyui.net.*
import everyui.render.Platform

/** The TV demo's row (TvDemo, `screen=row`), as a television's Home has one: thirty cards ("Card 1" to "Card 30") in a
  * row that scrolls along to keep the focused one in its middle, the focus starting on the first. What the keys reveal
  * slides under the remote's pointer where it rests on the row, and takes no focus from it (`Pointer.moved`). */
class TvRowScreen extends UIScreen {
  override def manager: ScreenManager = TvDemo
  override def title: String = "Row"
  override def path: URLPath = path"/row"

  private val cards: Vector[Button] = Vector.tabulate(TvRowScreen.count) { i =>
    val card = Button.bound("Card " + (i + 1).toString, () => Platform.log("tv: pressed Card " + (i + 1).toString))
    card.minWidth @= 140.0
    card
  }
  private val row = new ScrollContainer(horizontal = true) {
    position.left @= 30.0
    position.top @= 120.0
    size.width @= 900.0
    size.height @= 80.0
    revealAlign @= Some(0.5)
    content.padding @= 10.0
    content.layout @= Some(HorizontalLayout(20.0))
  }

  override def defaultFocus(): Component = cards.head

  override def createUI(): Task[Unit] = Task {
    row.content.children @= cards
    container.children += row
  }

  override protected def activate(): Task[Unit] = super.activate().map(_ => Platform.log("tv: row shown"))
}

object TvRowScreen {
  /** How many cards the row holds. */
  val count: Int = 30
}
