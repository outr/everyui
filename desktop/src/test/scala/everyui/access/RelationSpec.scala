package everyui.access

import everyui.component.*
import everyui.render.Nodes
import everyui.text.TextArea
import everyui.{FxSpec, ui}
import javafx.scene.AccessibleAttribute

/** What labels a component and what describes it, on the screen (`Component.labelledBy`, `describedBy`), as JavaFX's
  * accessibility asks for them: the label as the node's `LABELED_BY` (macOS's title element, Windows' name for a field)
  * and the words of what describes it after its own help text (`HELP`), as they stand when asked. */
class RelationSpec extends FxSpec {
  private def onScreen[T](parts: Component*)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children ++= parts
    }
    try test finally fx(ui.children.clear())
  }

  private def asked(c: Component, a: AccessibleAttribute): AnyRef = fx(c.node.fx.queryAccessibleAttribute(a))

  private def labeller(c: Component): AnyRef = asked(c, AccessibleAttribute.LABELED_BY)

  private def help(c: Component): String = asked(c, AccessibleAttribute.HELP) match {
    case s: String => s
    case _ => ""
  }

  // the words of a node as JavaFX's reader takes a label's name
  private def text(n: AnyRef): String = fx(n.asInstanceOf[javafx.scene.Node].queryAccessibleAttribute(AccessibleAttribute.TEXT)) match {
    case s: String => s
    case _ => ""
  }

  "A field's label" should {
    "be what labels the field, the words a reader names it by" in {
      val input = fx(new TextInput("Email"))
      onScreen(input) {
        val field = fx(input.childComponents.collectFirst { case v: InputView => v }.get)
        val caption = fx(input.childComponents.collectFirst { case t: TextView => t }.get)
        labeller(field) should be theSameInstanceAs caption.node.fx
        text(labeller(field)) shouldBe "Email"
      }
    }
  }

  "A component labelled by words on the screen" should {
    "say them as its label, a box of lines and a picture too, and nothing once it is not" in {
      val name = fx(TextView("Notes"))
      val box = fx {
        val c = new Container
        c.size.width @= 40.0
        c.size.height @= 40.0
        c.labelledBy @= Some(name)
        c
      }
      val area = fx {
        val a = new TextArea("Write here")
        a.labelledBy @= Some(name)
        a
      }
      val picture = fx {
        val p = new Component(Nodes.image("", 20.0, 20.0))
        p.labelledBy @= Some(name)
        p
      }
      onScreen(name, box, area, picture) {
        labeller(box) should be theSameInstanceAs name.node.fx
        labeller(picture) should be theSameInstanceAs name.node.fx
        val lines = fx(area.childComponents.collectFirst { case v: InputView => v }.getOrElse(area))
        fx(lines.labelledBy @= Some(name))
        labeller(lines) should be theSameInstanceAs name.node.fx
        fx(box.labelledBy @= None)
        labeller(box) shouldBe null
      }
    }
  }

  "A component described by words on the screen" should {
    "say them after its own description, as they stand, and its own alone once it is not" in {
      val hint = fx(TextView("Saves your changes"))
      val button = fx {
        val b = new Button("Save", () => ())
        b.accessibleDescription @= "Ctrl+S"
        b.describedBy @= Some(hint)
        b
      }
      val plain = fx {
        val b = new Button("Open", () => ())
        b.describedBy @= Some(hint)
        b
      }
      onScreen(hint, button, plain) {
        help(button) shouldBe "Ctrl+S. Saves your changes"
        help(plain) shouldBe "Saves your changes"
        fx(hint.content @= "Saves your changes to the cloud")
        help(button) shouldBe "Ctrl+S. Saves your changes to the cloud"
        fx(button.describedBy @= None)
        help(button) shouldBe "Ctrl+S"
      }
    }

    "say the words of what it holds, where that is a box of words" in {
      val first = fx(TextView("Ends"))
      val second = fx(TextView("in three days"))
      val note = fx {
        val c = new Container
        c.children ++= List(first, second)
        c
      }
      val button = fx {
        val b = new Button("Renew", () => ())
        b.describedBy @= Some(note)
        b
      }
      onScreen(note, button) {
        help(button) shouldBe "Ends in three days"
      }
    }
  }
}
