package everyui.seam

import everyui.async.Task
import everyui.component.*
import everyui.dialog.{DialogAction, DialogPanel}
import everyui.focus.Focus
import everyui.menu.{Menu, MenuItem}
import everyui.picker.FilterPicker
import everyui.render.Nodes
import everyui.{FxSpec, ui}

/** A picker and a dialog put up as a sheet are as wide as a menu's sheet (`OverlaySheet.widest`, the same value as
  * `Menu.sheetWidest`): as wide as the screen up to it, where they kept the panel's own width (a picker 640 or less, a
  * dialog 480), so an app's sheets lined up only where it had copied the menu's. Done app-side: every sheet 520 wide
  * at most, set once. */
class SheetWidthSpec extends FxSpec {
  private def onScreen[T](test: Container => T): T = {
    val box = fx {
      ui.children.clear()
      val c = new Container
      c.size.width @= 600.0
      c.size.height @= 400.0
      ui.children += c
      c
    }
    try test(box) finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      OverlaySheet.widest @= 640.0
      FilterPicker.defaults.presentation.reset()
      DialogPanel.defaults.presentation.reset()
      Menu.defaults.presentation.reset()
    }
  }

  private def sheets(): (Menu, FilterPicker[String], DialogPanel) = {
    val anchor = fx {
      val b = new Component(Nodes.container())
      b.focusable @= true
      b.size.width @= 80.0
      b.size.height @= 30.0
      ui.children += b
      b
    }
    val menu = fx(Menu.below(anchor, List(MenuItem("One"), MenuItem("Two"))))
    fx(Modal.close())
    val picker = fx(FilterPicker.show[String](_ => Task.pure(Vector("a")), identity, identity)(_ => ()))
    fx(picker.close())
    val dialog = fx {
      val d = new DialogPanel("Rename", List(new TextView { content @= "Words" }),
        List(DialogAction("OK", () => Modal.close(), default = true)))
      d.open()
      d
    }
    (menu, picker, dialog)
  }

  "Every sheet (a menu's, a picker's, a dialog's)" should {
    "be as wide as the screen up to the widest a sheet is, set once for all of them" in onScreen { _ =>
      fx {
        Menu.defaults.presentation @= (_ => OverlayForm.Sheet)
        FilterPicker.defaults.presentation @= (_ => OverlayForm.Sheet)
        DialogPanel.defaults.presentation @= (_ => OverlayForm.Sheet)
      }
      val screen = fx(ui.size.width())
      val (menu, picker, dialog) = sheets()
      fx(List(menu.size.width(), picker.size.width(), dialog.size.width())) shouldBe
        List.fill(3)(math.min(screen, 640.0))
      fx(Modal.close())
      fx(Menu.sheetWidest @= 520.0)
      fx(OverlaySheet.widest()) shouldBe 520.0
      val (menu2, picker2, dialog2) = sheets()
      fx(List(menu2.size.width(), picker2.size.width(), dialog2.size.width())) shouldBe
        List.fill(3)(math.min(screen, 520.0))
      // in the middle of the foot of the screen
      fx(dialog2.position.left()) shouldBe fx((ui.size.width() - dialog2.size.width()) / 2.0) +- 0.5
    }
  }

  "A picker and a dialog that are not sheets" should {
    "keep their own widths" in onScreen { _ =>
      val (_, picker, dialog) = sheets()
      fx(picker.size.width()) shouldBe fx(math.min(FilterPicker.width, ui.size.width() - 32.0))
      fx(dialog.size.width()) shouldBe
        fx(math.min(DialogPanel.width, ui.size.width() - DialogPanel.defaults.look().screenSides))
    }
  }
}
