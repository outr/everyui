package everyui.text

import everyui.component.{InputView, TextInput}
import everyui.focus.Focus
import everyui.render.Host
import everyui.{FxSpec, ui}
import javafx.event.Event
import javafx.scene.control.TextInputControl
import javafx.scene.input.{KeyCode, KeyEvent}

/** A field keeps the focus while its window has not the system's (Matt's ruling of 2026-12-01: the web focuses like the
  * web): another window put in front, as Alt+Tab to another app does, and the field's own taken back; what is typed
  * then lands in the field, after its words, none of them replaced. JavaFX takes `focused` from the field as its window
  * loses the system's, its scene's focus owner kept, and gives it back as the window comes back, and the field keeps
  * the focus throughout (on Qt it lost it for good: QtWindowFocusSpec). */
class WindowAwaySpec extends FxSpec {
  private def control(t: TextInput): TextInputControl =
    t.children().collectFirst { case v: InputView => v.node.fx.asInstanceOf[TextInputControl] }.get

  "A field" should {
    "keep the focus while another window is in front, and take what is typed once its own is back" in {
      onStage()
      val other = fx(new javafx.stage.Stage())
      val field = fx {
        ui.children.clear()
        val t = new TextInput("Name")
        t.value @= "words"
        ui.children += t
        t
      }
      // each move of the scene's focus owner, said with what fails (JavaFX's TextField chooses all of itself as the
      // focus owner moves onto it, which a failure here once showed: all five letters chosen once the window was back)
      var owners = List.empty[String]
      val moved: javafx.beans.value.ChangeListener[javafx.scene.Node] = (_, was, now) =>
        owners = owners :+ (String.valueOf(was) + " -> " + String.valueOf(now))
      fx(Host.scene.focusOwnerProperty.addListener(moved))
      try {
        val c = fx(control(field))
        // its skin made first (JavaFX's TextField chooses all of a field that is the focus owner as its skin is made)
        fx(c.applyCss())
        fx(field.focus())
        eventually(c.isFocused) shouldBe true
        fx(c.end())
        // another window in front (Xvfb has no window manager, so it is given the focus as Alt+Tab would)
        fx {
          other.setScene(new javafx.scene.Scene(new javafx.scene.layout.Pane(), 40, 40))
          other.show()
        }
        // (asked again until it holds: X takes the focus where it will as windows are mapped and unmapped)
        eventually {
          if (c.isFocused) other.requestFocus()
          !c.isFocused
        } shouldBe true
        fx(Focus.focused().contains(field)) shouldBe true
        fx(Host.scene.getFocusOwner eq c) shouldBe true
        // and the app's window back
        fx(other.hide())
        eventually {
          if (!c.isFocused) Host.scene.getWindow.requestFocus()
          c.isFocused
        } shouldBe true
        withClue("the focus owner moved: " + fx(owners).mkString("; ") + "\n") {
          fx((field.value(), c.getText, c.getSelection.getLength)) shouldBe (("words", "words", 0))
        }
        fx {
          val typed = new KeyEvent(KeyEvent.KEY_TYPED, "Z", "", KeyCode.UNDEFINED, false, false, false, false)
          Event.fireEvent(Host.scene.getFocusOwner, typed)
        }
        eventually(field.value() == "wordsZ")
        fx(field.value()) shouldBe "wordsZ"
        fx(Focus.focused().contains(field)) shouldBe true
      } finally {
        fx {
          Host.scene.focusOwnerProperty.removeListener(moved)
          other.hide()
          ui.children.clear()
        }
        offStage()
      }
    }
  }
}
