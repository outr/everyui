package everyui.seam

import everyui.async.Task
import everyui.component.*
import everyui.dialog.{DialogAction, DialogPanel}
import everyui.focus.Focus
import everyui.picker.FilterPicker
import everyui.render.Nodes
import everyui.{FxSpec, ui}

/** A picker and a dialog dropped from the button that opened them (`OverlayForm.Drop` with an anchor), done app-side:
  * a model picker dropped under its button as a menu is, and a small dialog (a popover's) under its own, where both
  * went up `Centred` whatever their presentation said, having nothing to drop from. Without an anchor a `Drop` is
  * still put up as before, and EveryUI's own presentation is unchanged. */
class DropAnchorSpec extends FxSpec {
  private def onScreen[T](test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      val c = new Container
      c.size.width @= 600.0
      c.size.height @= 400.0
      c.position.left @= 40.0
      c.position.top @= 20.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      FilterPicker.defaults.presentation.reset()
      DialogPanel.defaults.presentation.reset()
    }
  }

  private def button(box: Container, top: Double): Component = fx {
    val b = new Component(Nodes.container())
    b.focusable @= true
    b.size.width @= 80.0
    b.size.height @= 30.0
    b.position.left @= 60.0
    b.position.top @= top
    box.children += b
    b
  }

  private val names = Vector("a", "b")
  private def picker(): FilterPicker[String] = new FilterPicker[String](_ => Task.pure(names), identity, identity)
  private def dialog(): DialogPanel = new DialogPanel("Rename", List(new TextView { content @= "Words" }),
    List(DialogAction("OK", () => Modal.close(), default = true)))

  // where a panel dropped from `b` goes: under it at its start, kept 8 from the screen's sides
  private def under(panel: Container, b: Component): (Double, Double) = fx {
    (math.max(8.0, math.min(b.absoluteLeft, ui.size.width() - panel.size.width() - 8.0)),
      b.absoluteTop + b.size.height() + 4.0)
  }

  "A picker given an anchor" should {
    "drop from it where its presentation says Drop, and go up a fifth of the way down without one" in onScreen {
      box =>
        val b = button(box, 10.0)
        fx(FilterPicker.defaults.presentation @= (_ => OverlayForm.Drop))
        val dropped = fx {
          val p = picker()
          p.open(anchor = Some(b))
          p
        }
        fx((dropped.position.left(), dropped.position.top())) shouldBe under(dropped, b)
        fx(dropped.close())
        val loose = fx {
          val p = picker()
          p.open()
          p
        }
        fx(loose.position.top()) shouldBe fx(math.max(16.0, ui.size.height() * 0.12))
    }
    "go up as EveryUI's own presentation says, anchor or not" in onScreen { box =>
      val b = button(box, 10.0)
      val p = fx {
        val p = picker()
        p.open(anchor = Some(b))
        p
      }
      fx(p.position.top()) shouldBe fx(math.max(16.0, ui.size.height() * 0.12))
    }
  }

  "A dialog given an anchor" should {
    "drop from it over an undimmed screen, and be told whether it fits there" in onScreen { box =>
      val b = button(box, 10.0)
      fx(DialogPanel.defaults.presentation @= (a => if (a.fits) OverlayForm.Drop else OverlayForm.Sheet))
      val dropped = fx {
        val d = dialog()
        d.open(anchor = Some(b))
        d
      }
      fx((dropped.position.left(), dropped.position.top())) shouldBe under(dropped, b)
      fx(dropped.parent().get.backgroundColor().alpha) shouldBe 0.0
      fx(Modal.close())
      // too near the foot of the screen to drop: up as a sheet, as the app's presentation says
      val low = button(box, fx(ui.size.height()) - 80.0)
      val sheet = fx {
        val d = dialog()
        d.open(anchor = Some(low))
        d
      }
      fx(sheet.position.top() + sheet.size.height()) shouldBe fx(ui.size.height()) +- 0.5
    }
    "go up in the middle without one, as before" in onScreen { _ =>
      fx(DialogPanel.defaults.presentation @= (_ => OverlayForm.Drop))
      val d = fx {
        val d = dialog()
        d.open()
        d
      }
      fx(d.position.top() + d.size.height() / 2.0) shouldBe fx(ui.size.height() / 2.0) +- 1.0
    }
  }
}
