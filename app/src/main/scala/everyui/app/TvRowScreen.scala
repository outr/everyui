package everyui.app

import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, Component, ScrollContainer}
import everyui.layout.{HorizontalLayout, VerticalLayout}
import everyui.net.*
import everyui.render.Platform

/** The TV demo's row (TvDemo, `screen=row`), as a television's Home has one: thirty cards ("Card 1" to "Card 30") in a
  * row that scrolls along to keep the focused one in its middle, the focus starting on the first. What the keys reveal
  * slides under the remote's pointer where it rests on the row, and takes no focus from it (`Pointer.moved`). The row is
  * in a page that scrolls down, as a Home's rails are, neither placed by the app: the first card focused works out its
  * place on the page through them and the root, whose places were never written (webOS 3's Chromium reads a style not
  * set as null, which stopped NaboTV's Home there). */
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
    size.width @= 900.0
    size.height @= 80.0
    revealAlign @= Some(0.5)
    content.padding @= 10.0
    content.layout @= Some(HorizontalLayout(20.0))
  }

  override def defaultFocus(): Component = cards.head

  // the page the row is in, scrolling down, its own place never written (the layout puts the row in it)
  private val page = new ScrollContainer {
    size.width @= 960.0
    size.height @= 540.0
    content.padding @= 30.0
    content.layout @= Some(VerticalLayout(20.0))
  }

  override def createUI(): Task[Unit] = Task {
    row.content.children @= cards
    page.content.children += row
    container.children += page
  }

  override protected def activate(): Task[Unit] = super.activate().map(_ => Platform.log("tv: row shown"))
}

object TvRowScreen {
  /** How many cards the row holds. */
  val count: Int = 30
}
