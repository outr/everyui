package everyui.menu

import everyui.component.{Button, ButtonStyle, Component, MaterialIconView, TextView}
import everyui.dialog.{DialogAction, DialogButton}
import everyui.font.MaterialIcon
import everyui.theme.{Palette, Theme}
import everyui.{FxSpec, ui}

/** What is dangerous is drawn in the theme's one danger colour wherever it is: a menu's dangerous entry (its words and
  * its icon) as a dangerous button's words and a dialog's dangerous action's, never in the warning colour, in a dark
  * theme and a light one. */
class MenuDangerSpec extends FxSpec {
  private def inside(c: Component): List[Component] = c.childComponents.toList.flatMap(k => k :: inside(k))

  private def words(c: Component, said: String): TextView =
    inside(c).collectFirst { case t: TextView if t.content() == said => t }.get

  private def shown[T <: Component](c: T): T = {
    ui.children.clear()
    ui.children += c
    c
  }

  "A dangerous menu entry" should {
    "be drawn in the danger colour, as a dangerous button and dialog action are, in either theme" in {
      val was = fx(Theme.palette())
      try {
        List("dark" -> Palette.dark, "light" -> Palette.light).foreach { case (name, palette) =>
          fx(Theme.palette @= palette)
          val row = fx(shown(new MenuRow(MenuItem("Delete", () => (), MaterialIcon.Delete, danger = true), 260.0, 14.0)))
          val ink = fx(words(row, "Delete").color())
          withClue(name + ": ") {
            ink shouldBe fx(Theme.dangerText())
            ink should not be fx(Theme.warning())
            fx(inside(row).collectFirst { case i: MaterialIconView => i.color() }) shouldBe Some(ink)
            val button = fx(shown(new Button("Delete", style = ButtonStyle.Text)))
            fx(button.danger @= true)
            fx(words(button, "Delete").color()) shouldBe ink
            val action = fx(shown(new DialogButton(DialogAction("Delete", () => (), danger = true))))
            fx(words(action, "Delete").color()) shouldBe ink
            // an entry that is not dangerous keeps the text colour
            val plain = fx(shown(new MenuRow(MenuItem("Open", () => ()), 260.0, 14.0)))
            fx(words(plain, "Open").color()) shouldBe fx(Theme.text())
          }
        }
      }
      finally fx {
        Theme.palette @= was
        ui.children.clear()
      }
    }
  }
}
