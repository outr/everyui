package everyui.dialog

import everyui.async.Task
import everyui.component.*
import everyui.focus.Focus
import everyui.render.Nodes
import everyui.{FxSpec, ui}
import reactify.*

/** Return and Escape in EveryUI's dialogs: Return presses the default button (drawn as the primary, with the focus as
  * the dialog opens) wherever the focus in the dialog is on nothing that takes Return itself, and Escape presses the
  * cancel. Voidcraft's ask for the camera and microphone on Qt ("Use your camera and microphone?") opened on Don't
  * allow, so Return refused and the dialog only seemed to close; it now opens on Allow, which Return presses. Another
  * button with the focus is pressed by Return, as OK on a remote presses it, and a field being typed in keeps Return. */
class DialogDefaultSpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def onScreen[T](test: => T): T = {
    fx {
      ui.children.clear()
      val c = new Component(Nodes.container())
      c.focusable @= true
      c.size.width @= 100.0
      c.size.height @= 40.0
      ui.children += c
      c.focus()
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  // a dialog of EveryUI's own kind, as the call's ask is: Don't allow (cancel) and Allow (default), what was pressed
  private def asking(): (Dialog, Var[List[String]]) = {
    val pressed: Var[List[String]] = Var(Nil)
    val d = fx {
      val d = new Dialog("Use your camera and microphone?", 360.0)
      d.body.children += TextView("The call wants them.", 14.0)
      d.button("Don't allow", () => pressed @= pressed() :+ "refuse", cancel = true)
      d.button("Allow", () => pressed @= pressed() :+ "allow", default = true)
      d.open()
      d
    }
    (d, pressed)
  }

  private def focusedLabel: Option[String] = fx(Focus.focused().collect { case b: Button => b.label() })

  "A Dialog" should {
    "open on its default button, drawn as the primary, and press it on Return" in onScreen {
      val (d, pressed) = asking()
      focusedLabel shouldBe Some("Allow")
      fx(d.defaultButton().map(_.label())) shouldBe Some("Allow")
      press("Enter")
      pressed() shouldBe List("allow")
      fx(Modal.showing) shouldBe false
    }
    "press its cancel on Escape, and close" in onScreen {
      val (_, pressed) = asking()
      press("Escape")
      pressed() shouldBe List("refuse")
      fx(Modal.showing) shouldBe false
    }
    "press the default on Return with the focus on nothing, or on its words" in onScreen {
      val (_, pressed) = asking()
      fx(Focus.focused @= None)
      press("Enter")
      pressed() shouldBe List("allow")
      val (d2, again) = asking()
      fx(Focus.focused @= Some(d2))
      press("Enter")
      again() shouldBe List("allow")
    }
    "press another button with the focus on Return, as OK on a remote does" in onScreen {
      val (_, pressed) = asking()
      press("ArrowLeft")
      focusedLabel shouldBe Some("Don't allow")
      press("Enter")
      pressed() shouldBe List("refuse")
    }
    "leave Return to a field being typed in" in onScreen {
      val pressed: Var[List[String]] = Var(Nil)
      val field = fx {
        val d = new Dialog("Rename")
        val f = new TextInput("Name")
        d.body.children += f
        d.button("Cancel", () => pressed @= pressed() :+ "cancel", cancel = true)
        d.button("Rename", () => pressed @= pressed() :+ "rename", default = true)
        d.show(f)
        f.editing @= true
        f
      }
      fx(field.typesEvent(everyui.event.KeyEvent(everyui.event.Key.Enter, "Enter"))) shouldBe true
      press("Enter")
      pressed() shouldBe Nil
      fx(Modal.showing) shouldBe true
    }
    "press no cancel when closed by its own button or by the app" in onScreen {
      val (d, pressed) = asking()
      fx(d.close())
      pressed() shouldBe Nil
      val (_, again) = asking()
      press("Enter")
      again() shouldBe List("allow")
    }
  }

  "A DialogPanel" should {
    "press its default on Return with the focus on nothing" in onScreen {
      val answer: Var[Option[Boolean]] = Var(None)
      fx(Dialogs.confirm("Publish?", "Everyone sees it.", "Publish").map(v => answer @= Some(v)).start())
      fx(Focus.focused @= None)
      press("Enter")
      answer() shouldBe Some(true)
    }
    "press the button with the focus, and Escape be its cancel" in onScreen {
      val answer: Var[Option[Boolean]] = Var(None)
      fx(Dialogs.confirm("Publish?", "Everyone sees it.", "Publish").map(v => answer @= Some(v)).start())
      press("ArrowLeft")
      press("Enter")
      answer() shouldBe Some(false)
      val again: Var[Option[Boolean]] = Var(None)
      fx(Dialogs.confirm("Publish?", "Everyone sees it.", "Publish").map(v => again @= Some(v)).start())
      press("Escape")
      again() shouldBe Some(false)
    }
  }
}
