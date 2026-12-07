package everyui.list

import everyui.component.MaterialIconView
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.motion.ReduceMotion
import everyui.tree.{Tree, TreeModel, TreeRow}
import everyui.{FxSpec, ui}
import reactify.*

/** A row's icon turns while its decoration says it is busy (`Decoration.iconBusy`), in a list and in a tree, and stands
  * still without it; a decoration replaced by a still one has the icon stop. */
class BusyIconSpec extends FxSpec {
  case class Folder(path: String, busy: Boolean)

  private def onScreen[T](c: everyui.component.Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      Focus.focused @= None
    }
  }

  private def dress(f: Folder): Decoration = Decoration(icon = Some(MaterialIcon.Sync), iconBusy = f.busy)

  // busy, and turning where motion is allowed
  private def turning(g: MaterialIconView): Unit = {
    fx(g.busy()) shouldBe true
    if (!fx(ReduceMotion())) fx(g.motion()) shouldBe List(MaterialIconView.turn)
  }

  private def still(g: MaterialIconView): Unit = {
    fx(g.busy()) shouldBe false
    fx(g.motion()) shouldBe Nil
  }

  "A list row's icon" should {
    "turn while its decoration is busy, and stand still without it" in {
      val list = fx(VirtualList.text[Folder](Var(Vector(Folder("a", busy = true), Folder("b", busy = false))), _.path,
        _.path, dress))
      onScreen(list) {
        def glyph(i: Int): MaterialIconView = fx(list.rowAt(i).get.asInstanceOf[TextRow[Folder]].label.glyph)
        fx(glyph(0).visible()) shouldBe true
        turning(glyph(0))
        still(glyph(1))
      }
    }
    "stop as its decoration is replaced by a still one" in {
      val busy = scala.collection.mutable.Map("a" -> true)
      val list = fx(VirtualList.text[String](Var(Vector("a")), s => s, s => s,
        s => Decoration(icon = Some(MaterialIcon.Sync), iconBusy = busy(s))))
      onScreen(list) {
        val glyph = fx(list.rowAt(0).get.asInstanceOf[TextRow[String]].label.glyph)
        turning(glyph)
        busy("a") = false
        fx(list.redecorate("a"))
        still(glyph)
        busy("a") = true
        fx(list.redecorate("a"))
        turning(glyph)
      }
    }
    "not be busy where the decoration has no icon" in {
      val list = fx(VirtualList.text[String](Var(Vector("a")), s => s, s => s,
        _ => Decoration(iconBusy = true)))
      onScreen(list) {
        fx(list.rowAt(0).get.asInstanceOf[TextRow[String]].label.glyph.busy()) shouldBe false
      }
    }
  }

  "A tree row's icon" should {
    "turn while its decoration is busy, stand still without it, and follow its node's update" in {
      val model = fx(new TreeModel[Folder](_.path))
      val tree = fx(new Tree[Folder](model, _.path))
      fx {
        model.setChildren(None, List(Folder("a", busy = true), Folder("b", busy = false)))
        tree.decorate @= dress
      }
      onScreen(tree) {
        def row(i: Int): TreeRow[Folder] = fx(tree.list.rowAt(i).get.asInstanceOf[TreeRow[Folder]])
        val a = row(0)
        turning(fx(a.label.glyph))
        still(fx(row(1).label.glyph))
        fx(model.update(Folder("a", busy = false)))
        fx(tree.list.rowAt(0).get eq a) shouldBe true
        still(fx(a.label.glyph))
        fx(model.update(Folder("b", busy = true)))
        turning(fx(row(1).label.glyph))
      }
    }
  }
}
