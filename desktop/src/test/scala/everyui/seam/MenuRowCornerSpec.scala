package everyui.seam

import everyui.chat.{Completion, CompletionPopup}
import everyui.component.*
import everyui.focus.Focus
import everyui.menu.{Menu, MenuItem}
import everyui.theme.{Shape, Theme}
import everyui.{FxSpec, ui}

/** A menu's lit rows rounded as the app says (`Shape.menuRow`), done app-side: NaboTV's menus light a row as its tiles
  * light, at a 10 px corner inside a 10 px menu (its kit's MenuRow is a `Tile(10.0)`), where EveryUI's rows follow the
  * words' size (a 14 point menu's rows 4.9). The menu's corner was a role (`menu`); its rows' is one now too, which a
  * completion list's rows share. EveryUI's own (None) draws them as before. */
class MenuRowCornerSpec extends FxSpec {
  private def under[T](shape: Shape)(test: => T): T = {
    fx {
      ui.children.clear()
      Theme.shape @= shape
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
      Theme.shape.reset()
    }
  }

  // the rows of a completion list: its options, to a screen reader
  private def options(c: Component): List[Component] = c match {
    case box: Container =>
      (if (box.semantics().role == "option") List(box) else Nil) ++ box.children().toList.flatMap(options)
    case _ => Nil
  }

  private def menuRows(): (Menu, List[Double]) = fx {
    val m = Menu.show(List(MenuItem("Resume"), MenuItem("Start over")))
    (m, m.rows.map(_.radius()))
  }

  "NaboTV's menus (Shape(menu = 10, menuRow = 10))" should {
    "round a menu and its lit rows at 10" in under(Shape(menu = Some(10.0), menuRow = Some(10.0))) {
      val (menu, rows) = menuRows()
      fx(menu.radius()) shouldBe 10.0
      rows shouldBe List(10.0, 10.0)
    }
    "round a completion list's rows the same" in under(Shape(menuRow = Some(10.0))) {
      val popup = fx(new CompletionPopup(Vector(Completion("one", "one"), Completion("two", "two")), reactify.Var(0),
        200.0))
      fx(options(popup).map(_.radius())) shouldBe List(10.0, 10.0)
    }
  }

  "EveryUI's own shape" should {
    "round a menu's rows by its words, as before, and follow scale" in under(Shape()) {
      val (_, rows) = menuRows()
      rows shouldBe List.fill(2)(Menu.defaults.look().points * 0.35)
      fx(Theme.shape @= Shape(scale = 0.0))
      val (_, square) = menuRows()
      square shouldBe List(0.0, 0.0)
    }
  }
}
