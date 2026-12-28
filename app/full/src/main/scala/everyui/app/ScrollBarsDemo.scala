package everyui.app

import everyui.Color
import everyui.component.{Container, InputView, ScrollContainer, TextView}
import everyui.i18n.Direction
import everyui.layout.VerticalLayout
import everyui.list.VirtualList
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui
import reactify.*

/** Scrolls inside a scroll, each with its bar: a page 560 by 520 at (20, 20) that scrolls down, holding cards of words,
  * a rail, a list, a box of lines and a scroll down, all as wide as it, and beside it a plain page of words. On the
  * desktop, where the bars are the layer's own (`ScrollBar`), the page's stands clear of theirs. `theme=light`,
  * `rtl=true` for a right-to-left language, and `at=<pixels>` scrolls both pages that far. */
object ScrollBarsDemo {
  private val words = "A page of words long enough to run past the foot of its window, so that it scrolls. "

  private def card(n: Int, width: Double): Container = new Container {
    size.width @= width
    size.height @= 84.0
    backgroundColor := Theme.raised()
    children += new TextView {
      content @= n.toString + ". " + words
      color := Theme.text()
      position.left @= 14.0
      position.top @= 12.0
      size.width @= width - 28.0
    }
  }

  private def down(width: Double, height: Double): ScrollContainer = new ScrollContainer {
    size.width @= width
    size.height @= height
    content.layout @= Some(VerticalLayout(8.0))
  }

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    if (Platform.launchArg("rtl") == "true") Direction.set(true)
    ui.backgroundColor := Theme.background()
    val page = down(560.0, 520.0)
    page.position.left @= 20.0
    page.position.top @= 20.0
    val rail = new ScrollContainer(horizontal = true)
    rail.size.width @= 560.0
    rail.size.height @= 84.0
    rail.content.children ++= (0 until 16).map(i => new Container {
      position.left @= i * 100.0
      size.width @= 92.0
      size.height @= 84.0
      backgroundColor @= Color.fromHSB(i / 16.0, 0.4, 0.75)
    })
    val list = VirtualList.text(Var((1 to 60).toVector.map("Row " + _)), (w: String) => w, (w: String) => w)
    list.size.width @= 560.0
    list.size.height @= 130.0
    val field = new InputView(multiline = true)
    field.size.width @= 560.0
    field.size.height @= 80.0
    field.text @= words * 12
    val inner = down(560.0, 140.0)
    inner.content.children ++= (1 to 6).map(card(_, 560.0))
    page.content.children ++= List(card(1, 560.0), rail, list, field, inner) ++ (2 to 8).map(card(_, 560.0))
    val plain = down(280.0, 520.0)
    plain.position.left @= 600.0
    plain.position.top @= 20.0
    plain.content.children ++= (1 to 12).map(card(_, 280.0))
    ui.children ++= List(page, plain)
    Option(Platform.launchArg("at")).filter(_.nonEmpty).foreach { at =>
      Platform.after(0.5, () => List(page, plain, rail, inner).foreach(_.scrollTo(at.toDouble)))
    }
    Platform.log("bars ok")
  }
}
