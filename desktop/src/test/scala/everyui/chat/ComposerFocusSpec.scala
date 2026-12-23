package everyui.chat

import everyui.component.{Button, Container, Modal, TextInput}
import everyui.event.PointerEvent
import everyui.focus.Focus
import everyui.list.Pointers
import everyui.render.Host
import everyui.text.TextArea
import everyui.{FxSpec, ui}
import javafx.scene.control.TextInputControl
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import reactify.*

/** A composer's keys are its own wherever its field has the platform's focus, plain and rich: Right takes the
  * suggestion after each reply, one pressed before it came having moved nothing; once a dialog a click opened, which
  * took the caret from it, has closed; and once the platform has moved its focus by itself. The platform hands it to
  * the composer's field while a dialog still holds the focus layer's (letters then reached the field and its keys did
  * nothing); it comes
  * to the field while a dialog stays up, and goes back; a press that a drag took takes it off the field; and the
  * composer goes out of use and comes back. In a window, whose field really has JavaFX's focus. */
class ComposerFocusSpec extends FxSpec {
  private var sent: List[String] = Nil

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
  }

  override def afterAll(): Unit = {
    fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
    offStage()
    super.afterAll()
  }

  private def make(rich: Boolean): Composer = {
    val c = fx {
      sent = Nil
      val made = new Composer(d => sent = sent :+ d.text, touch = false)
      made.rich @= rich
      ui.children.clear()
      Focus.focused @= None
      Focus.visible @= false
      ui.children += made
      made.focusField()
      made
    }
    holds(c)
    c
  }

  private def area(c: Composer): TextArea = if (c.rich()) c.richField.editor.area.get else c.field
  private def control(t: TextArea): TextInputControl = t.field.get.node.fx.asInstanceOf[TextInputControl]

  // the field has the focus of both, asked for the window's again until it has (Xvfb has no window manager)
  private def holds(c: Composer): Unit = withClue("the field has not the focus: ") {
    eventually {
      if (!Host.scene.getWindow.isFocused) Host.scene.getWindow.requestFocus()
      control(area(c)).isFocused && area(c).editing() && Focus.focused().exists(_ eq area(c))
    } shouldBe true
  }

  private def press(code: KeyCode): Unit = fx {
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false))
    javafx.event.Event.fireEvent(window, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false))
  }

  private def takes(c: Composer, words: String): Unit = {
    fx {
      c.text @= ""
      c.suggestion @= Some(words)
    }
    press(KeyCode.RIGHT)
    fx(c.text()) shouldBe words
  }

  private def done(c: Composer): Unit = fx {
    while (Modal.showing) Modal.close()
    ui.children.clear()
    c.dispose()
    Focus.focused @= None
  }

  private def dialog(): Container = {
    val panel = new Container
    val name = new TextInput("Name")
    panel.size.width @= 320.0
    panel.size.height @= 80.0
    panel.children += name
    Modal.show(panel, name)
    panel
  }

  List(false, true).foreach { rich =>
    (if (rich) "A rich composer" else "A plain composer") should {
      "take the suggestion with Right after each reply, a Right before it moving nothing" in {
        val c = make(rich)
        (1 to 4).foreach { n =>
          fx(c.text @= "Message " + n)
          press(KeyCode.ENTER)
          sent.lastOption shouldBe Some("Message " + n)
          fx(c.busy @= true)
          press(KeyCode.RIGHT)
          fx(c.busy @= false)
          press(KeyCode.RIGHT)
          fx(Focus.focused().exists(_ eq area(c))) shouldBe true
          takes(c, "Next " + n)
          fx(c.text @= "")
        }
        done(c)
      }
      "keep the focus on Send as Stop comes and goes beside it" in {
        val c = make(rich)
        fx(c.busy @= true)
        val send = fx(Focus.candidates(c).collectFirst { case s: SendButton => s }.get)
        fx(send.focus())
        fx(c.busy @= false)
        fx(Focus.focused().exists(_ eq send)) shouldBe true
        fx(c.busy @= true)
        fx(Focus.focused().exists(_ eq send)) shouldBe true
        done(c)
      }
      "have the focus where a dialog closing handed it the platform's, nothing else having it" in {
        val c = make(rich)
        fx(Focus.focused @= None)
        fx(dialog())
        fx {
          control(area(c)).requestFocus()
          Modal.close()
        }
        holds(c)
        takes(c, "Tell me more")
        done(c)
      }
      "have the focus again once a dialog a click opened has closed, but not where it had been let go before" in {
        val c = make(rich)
        val open = fx {
          val b = new Button("Rename", () => dialog())
          b.position.top @= 500.0
          ui.children += b
          b
        }
        def click(): Unit = fx {
          val (x, y) = (open.absoluteLeft + open.size.width() / 2.0, open.absoluteTop + open.size.height() / 2.0)
          List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED).foreach { kind =>
            javafx.event.Event.fireEvent(open.node.fx, new MouseEvent(kind, x, y, x, y, MouseButton.PRIMARY, 1, false,
              false, false, false, kind == MouseEvent.MOUSE_PRESSED, false, false, false, false, true, null))
          }
        }
        click()
        fx(Modal.showing) shouldBe true
        fx(area(c).editing()) shouldBe false
        fx(Modal.close())
        holds(c)
        takes(c, "Tell me more")
        fx(Focus.focused @= None)
        click()
        fx(Modal.showing) shouldBe true
        fx(Modal.close())
        fx(Focus.focused()) shouldBe None
        done(c)
      }
      "give the platform's focus back to a dialog that is still up" in {
        val c = make(rich)
        fx(Focus.focused @= None)
        val panel = fx(dialog())
        val name = fx(panel.children().collectFirst { case t: TextInput => t }.get)
        eventually(name.editing()) shouldBe true
        fx(control(area(c)).requestFocus())
        eventually(name.field.get.node.fx.isFocused && name.editing() && !area(c).editing()) shouldBe true
        fx(Focus.focused().exists(_ eq name)) shouldBe true
        done(c)
      }
      "have the platform's focus again after a drag elsewhere that took it" in {
        val c = make(rich)
        val thumb = fx {
          val b = new Container
          b.size.width @= 40.0
          b.size.height @= 40.0
          b.position.top @= 500.0
          b.event.pointer.down.attach { (e: PointerEvent) =>
            e.consume()
            Pointers.track(_ => (), _ => ())
          }
          ui.children += b
          b
        }
        def mouse(kind: javafx.event.EventType[MouseEvent]): Unit =
          javafx.event.Event.fireEvent(thumb.node.fx, new MouseEvent(kind, 20.0, 520.0, 20.0, 520.0, MouseButton.PRIMARY,
            1, false, false, false, false, kind == MouseEvent.MOUSE_PRESSED, false, false, false, false, true, null))
        // (JavaFX leaves the field's focus alone as the press goes down; Qt and a browser take it, as here)
        fx {
          mouse(MouseEvent.MOUSE_PRESSED)
          Host.root.requestFocus()
        }
        fx(area(c).editing()) shouldBe false
        fx(mouse(MouseEvent.MOUSE_RELEASED))
        holds(c)
        takes(c, "Tell me more")
        done(c)
      }
      "have the platform's focus again once it is back in use" in {
        val c = make(rich)
        fx {
          c.enabled @= false
          // (Qt takes the focus off a field as it is put out of use)
          Host.root.requestFocus()
        }
        fx(area(c).editing()) shouldBe false
        fx(c.enabled @= true)
        holds(c)
        takes(c, "Tell me more")
        done(c)
      }
    }
  }
}
