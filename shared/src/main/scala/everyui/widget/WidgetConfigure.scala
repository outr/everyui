package everyui.widget

import everyui.component.{Container, ScrollContainer}
import everyui.list.ListRow
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** A widget's configure screen, shown as it is placed and as it is set again: its kind's choices by group with a box
  * each (several mail accounts, calendars across accounts, any mix), or a radio button where the kind takes one
  * (`WidgetKind.single`), their pictures beside them where they have any, each of its settings as chips of which one is
  * lit, or as rows where there are many (`WidgetKind.settings`), "Counts only" where the kind offers it, and Cancel and
  * Done. It opens at what is chosen, and says so while the choices or a setting's options load and where they cannot
  * be (`WidgetConfigurePage`). Many choices have a search field over them (`WidgetKind.searchFrom`). `done` hears the
  * setup chosen, or None for Cancel. */
object WidgetConfigure {
  /** The choices by group, the groups in the order they first come and each one's choices in theirs. */
  def grouped(choices: Vector[WidgetChoice]): Vector[(String, Vector[WidgetChoice])] =
    choices.map(_.group).distinct.map(g => g -> choices.filter(_.group == g))

  /** What is chosen as the screen opens: what the widget was set to, or the kind's defaults among what is offered where
    * nothing was chosen (`WidgetSetup.resolved`), as the widget draws them. */
  def initial(kind: WidgetKind, offered: Vector[WidgetChoice], setup: Option[WidgetSetup]): WidgetSetup =
    WidgetSetup.resolved(kind, offered, setup)

  def show(kind: WidgetKind, setup: Option[WidgetSetup], done: Option[WidgetSetup] => Unit): Unit = {
    ui.backgroundColor := Theme.background()
    val width = math.max(200.0, math.min(ui.size.width() - Theme.density().of(32.0), 520.0))
    val gap = Theme.density().of(16.0)
    // the choices' search field, where they are many, over what scrolls; nothing until then
    val header = new Container {
      size.width := ui.size.width()
      size.height @= 0.0
    }
    val scroll = new ScrollContainer {
      position.top := header.size.height()
      size.width := ui.size.width()
      size.height := math.max(0.0, ui.size.height() - header.size.height())
    }
    ui.children ++= List(header, scroll)
    val page = new WidgetConfigurePage(kind, setup, width, scroll, done)
    page.search.attach(_.foreach { field =>
      field.position.left := ListRow.along(gap, field.size.width(), ui.size.width())
      field.position.top @= gap
      header.children += field
      header.size.height := gap + field.size.height()
    })
    val column = page.column
    // from the side the language reads from, on a screen wider than it
    column.position.left := ListRow.along(0.0, column.size.width(), ui.size.width())
    scroll.content.children += column
  }
}
