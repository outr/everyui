package everyui.render

import javafx.scene.control.skin.TextAreaSkin
import javafx.scene.control.{ScrollPane, Skin, TextArea}
import javafx.scene.input.ScrollEvent

/** A JavaFX `TextArea` (a box of lines) whose pastes, by the keys or the context menu, are put to the app before they
  * land (`Pasting`), and whose caret blinks only while it has the focus (`PastingTextField`).
  *
  * The wheel over it scrolls its words while they can go the way it turns, and otherwise goes on to what it is in (the
  * page), or, `contained` (`ScrollChain.Contain`), is kept where its words overflow the way it turns. JavaFX's own
  * scroll passes on a turn it cannot take only where the platform has no touch screen; with one it keeps every turn,
  * so the choice is made here, before its scroll hears the turn. */
final class PastingTextArea extends TextArea with Related {
  override def queryAccessibleAttribute(attribute: javafx.scene.AccessibleAttribute, parameters: Object*): Object =
    answered(attribute, super.queryAccessibleAttribute(attribute, parameters*))

  /** Whether a turn its words cannot take is kept where they overflow its way, rather than going on to the page. */
  var contained: Boolean = false

  override def paste(): Unit = Pasting.paste(this, () => super.paste())

  override protected def createDefaultSkin(): Skin[?] = new TextAreaSkin(this) {
    override def setCaretAnimating(value: Boolean): Unit = super.setCaretAnimating(value && getSkinnable.isFocused)
  }

  addEventFilter(ScrollEvent.SCROLL, (e: ScrollEvent) => scroll.foreach { s =>
    val (long, wide) = overflows(s)
    val down = long && moves(e.getDeltaY, s.getVvalue, s.getVmin, s.getVmax)
    val across = wide && moves(e.getDeltaX, s.getHvalue, s.getHmin, s.getHmax)
    if (!down && !across) {
      e.consume()
      if (!(contained && ((long && e.getDeltaY != 0.0) || (wide && e.getDeltaX != 0.0))) && getParent != null)
        javafx.event.Event.fireEvent(getParent, e.copyFor(getParent, getParent))
    }
  })

  // its scroll, once its skin has made it
  private def scroll: Option[ScrollPane] = lookup(".scroll-pane") match {
    case s: ScrollPane => Some(s)
    case _ => None
  }

  // whether a turn of `delta` (down or right negative, as JavaFX gives it) moves a scroll at `at` between `min` and `max`
  private def moves(delta: Double, at: Double, min: Double, max: Double): Boolean =
    (delta < 0.0 && at < max) || (delta > 0.0 && at > min)

  // whether its words are longer, and wider, than what shows of them
  private def overflows(s: ScrollPane): (Boolean, Boolean) = {
    val content = s.getContent.getLayoutBounds
    val view = s.getViewportBounds
    (content.getHeight > view.getHeight + 0.5, content.getWidth > view.getWidth + 0.5)
  }
}
