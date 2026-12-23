package everyui.widget

/** A widget's words' style: a title, the body, a caption under them, or a count drawn large (an unread count). */
enum WidgetText {
  case Title, Body, Caption, Count
}

object WidgetText {
  /** The size `style` is drawn at, in points (Android's sp), before the person's text size and a `Scaled`. */
  def points(style: WidgetText): Double = style match {
    case Title => 16.0
    case Body => 14.0
    case Caption => 12.0
    case Count => 30.0
  }
}
