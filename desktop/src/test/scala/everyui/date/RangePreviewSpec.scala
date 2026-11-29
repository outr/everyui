package everyui.date

import everyui.component.Component
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.{FxSpec, ui}
import javafx.scene.input.{KeyCode, KeyEvent}
import reactify.*

/** A range picker's preview, from its start to the day pointed at or with the focus: the focus counts only where it is
  * drawn (the keys moving it, as Matt's rulings of 2026-10-21 and 2026-11-29 have it), and the pointer only where it
  * is a mouse, which rests on a day; a finger's tap leaves no preview. */
class RangePreviewSpec extends FxSpec {
  private val today = CalendarDate(2026, 9, 29)
  private def day(m: Int, d: Int): CalendarDate = CalendarDate(2026, m, d)

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      Focus.focused @= None
      c.position.left @= 100.0
      c.position.top @= 50.0
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      Focus.focused @= None
    }
  }

  private var presses = 0
  // a day clicked (by a finger, where `finger`), its press first
  private def click(c: CalendarDay, finger: Boolean = false): Unit = fx {
    presses += 1
    Focus.pointerDown(PointerEvent(PointerKind.Down, 1.0 + presses, 1.0, finger = finger))
    Focus.pointerUp()
    c.event.click @= PointerEvent(PointerKind.Click, c.absoluteLeft + 5.0, c.absoluteTop + 5.0, finger = finger)
  }

  private def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
  }

  "A range picker's preview" should {
    "not follow the focus a click left on the start, as the month turns" in {
      val picker = fx(new DateRangePicker(Var(Option.empty[DateRange]), today = today))
      val calendar = picker.calendar
      onScreen(picker) {
        click(fx(calendar.dayOf(day(9, 3)).get))
        fx(picker.choice()) shouldBe RangeChoice(Some(day(9, 3)), None)
        fx(calendar.page(1))
        fx(calendar.mark(day(10, 1)).preview) shouldBe false
        fx(calendar.pointing()) shouldBe None
        // the keys bring the focus into sight, and the preview with it
        press(KeyCode.RIGHT)
        fx(calendar.pointing()) shouldBe Some(day(10, 4))
        fx(calendar.mark(day(10, 1)).preview) shouldBe true
      }
    }
    "leave no preview where a finger tapped, and follow a mouse" in {
      val picker = fx(new DateRangePicker(Var(Option.empty[DateRange]), today = today))
      val calendar = picker.calendar
      onScreen(picker) {
        val start = fx(calendar.dayOf(day(9, 3)).get)
        click(start, finger = true)
        val later = fx(calendar.dayOf(day(9, 8)).get)
        fx(later.event.pointer.enter @= PointerEvent(PointerKind.Enter, 0.0, 0.0, finger = true))
        fx(calendar.pointing()) shouldBe None
        fx(calendar.mark(day(9, 5)).preview) shouldBe false
        fx(later.event.pointer.enter @= PointerEvent(PointerKind.Enter, 0.0, 0.0))
        fx(calendar.pointing()) shouldBe Some(day(9, 8))
        fx(calendar.mark(day(9, 5)).preview) shouldBe true
      }
    }
  }
}
