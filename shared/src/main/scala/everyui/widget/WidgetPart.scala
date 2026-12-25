package everyui.widget

import everyui.component.Component

/** A part of a widget's configure screen: what it shows, down the page, and the option the screen opens at in it, the
  * one chosen or else its first (none where it offers nothing). */
private[widget] case class WidgetPart(components: Vector[Component], start: Option[Component] = None)
