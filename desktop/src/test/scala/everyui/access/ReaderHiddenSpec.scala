package everyui.access

import everyui.component.*
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.dialog.{DialogAction, Dialogs}
import everyui.{FxSpec, ui}
import javafx.scene.AccessibleAttribute

/** What a screen reader passes over, with all it holds (`Component.readerHidden`: what an open dialog covers), as
  * JavaFX's accessibility walks the tree: left out of the children of what holds it (`CHILDREN`), and back as it is
  * shown to the reader again; under an open dialog, all of the screen it covers, and none of it once it closes. */
class ReaderHiddenSpec extends FxSpec {
  private def onScreen[T](parts: Component*)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children ++= parts
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
    }
  }

  // the nodes JavaFX gives a reader as `c`'s children
  private def told(c: Component): List[AnyRef] = fx(c.node.fx.queryAccessibleAttribute(AccessibleAttribute.CHILDREN)) match {
    case kids: java.util.List[?] => (0 until kids.size).map(i => kids.get(i).asInstanceOf[AnyRef]).toList
    case _ => Nil
  }

  "A component a reader passes over" should {
    "be left out of what holds it, and be back once it is not" in {
      val words = fx(TextView("Shown"))
      val glyph = fx(TextView("Hidden"))
      val box = fx {
        val c = new Container
        c.children ++= List(words, glyph)
        c
      }
      onScreen(box) {
        told(box) should contain allOf(words.node.fx, glyph.node.fx)
        fx(glyph.readerHidden @= true)
        told(box) should contain(words.node.fx)
        told(box) should not contain glyph.node.fx
        fx(glyph.readerHidden @= false)
        told(box) should contain allOf(words.node.fx, glyph.node.fx)
      }
    }
  }

  "An icon" should {
    "be passed over beside words, and be there once it says something itself" in {
      val words = fx(TextView("Shown"))
      val icons = fx(List.fill(6)(new MaterialIconView(MaterialIcon.PushPin, 18.0)))
      val box = fx {
        val c = new Container
        c.children ++= words :: icons
        c
      }
      onScreen(box) {
        def there = { val kids = told(box); icons.map(i => kids.contains(i.node.fx)) }
        told(box) should contain(words.node.fx)
        there shouldBe List.fill(6)(false)
        fx {
          icons(0).semantics @= Semantics(label = "Pinned")
          icons(1).tooltip @= "Pinned"
          icons(2).accessibleDescription @= "Pinned to the top"
          icons(3).event.click.attach(_ => ())
          icons(4).focusable @= true
        }
        there shouldBe List(true, true, true, true, true, false)
        // and passed over again once it says nothing, or while a dialog covers it
        fx {
          icons(0).semantics @= Semantics.Plain
          icons(1).readerHidden @= true
          icons(5).readerHidden @= true
          icons(5).readerHidden @= false
        }
        there shouldBe List(false, false, true, true, true, false)
      }
    }
  }

  "An open dialog" should {
    "keep the screen under its sheet from a reader, and give it back as it closes" in {
      val card = fx {
        val c = new Container
        c.size.width @= 100.0
        c.size.height @= 40.0
        c
      }
      onScreen(card) {
        val holder = fx(card.parent().get)
        told(holder) should contain(card.node.fx)
        fx(Dialogs.show("Rename", List(TextView("A new name")), close => List(DialogAction("Done", close))).start())
        eventually(Modal.showing) shouldBe true
        told(holder) should not contain card.node.fx
        // what the dialog is in is still there to be read
        told(holder) should not be empty
        fx(Modal.close())
        eventually(!Modal.showing) shouldBe true
        told(holder) should contain(card.node.fx)
      }
    }
  }
}
