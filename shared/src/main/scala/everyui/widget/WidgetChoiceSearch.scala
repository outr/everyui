package everyui.widget

import everyui.component.{Component, TextView}
import everyui.component.types.Live
import everyui.i18n.{Folding, Words}
import everyui.kit.SearchField
import everyui.theme.Theme
import reactify.*

/** The search field over a widget's many choices in its configure screen (`WidgetKind.searchFrom`): as it is typed in, the
  * choices without its words in their label or their group's are hidden, with no regard to case or accents, and so is a
  * group's title with none left. `none` says so where there are none at all, and is read out. What is chosen stays
  * chosen, hidden or not. `narrowed` hears each change. */
private[widget] class WidgetChoiceSearch(groups: Vector[(Option[Component], Vector[(WidgetChoice, Component)])],
                                         width: Double, narrowed: () => Unit) {
  val field: SearchField = new SearchField(width = width)
  val none: TextView = TextView(Words.noResults, Theme.typeScale().size(Theme.typeScale().body, 14.0), Theme.muted())
  none.liveRegion @= Live.Polite

  private val parts: Vector[Component] = none +: groups.flatMap((title, held) => title.toVector ++ held.map(_._2))
  // what is hidden leaves no gap
  parts.foreach(_.collapses @= true)
  none.visible @= false
  field.value.attach { words =>
    narrow(words)
    narrowed()
  }

  private def narrow(words: String): Unit = {
    val left = groups.map { (title, held) =>
      val shown = held.map { (choice, row) =>
        val found = Folding.finds(choice.label + " " + choice.group, words)
        row.visible @= found
        found
      }.contains(true)
      title.foreach(_.visible @= shown)
      shown
    }.contains(true)
    none.visible @= !left
  }
}
