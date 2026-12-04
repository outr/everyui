package everyui.text

import everyui.component.{Container, TextInput}
import everyui.focus.Focus
import everyui.kit.SearchField
import everyui.layout.VerticalLayout
import everyui.{FxSpec, ui}

/** Return in a field of one line, the same on every platform (`ReturnKey`, CONSUMING.md "Return in a field of one
  * line"): run twice, with a keyboard at hand (the web, the desktop, Qt: the focus is the caret) and with the keyboard
  * on the screen (a remote's, a phone's: `remote=true`, as Android, an iPhone and a TV's browser have it), since every
  * backend brings its return key to a TextInput as Enter through the app's key hook (Android's action key and an
  * iPhone's Return where the app does not hear the field's action, the web's and the desktop's Return as they are).
  * Done, Go and Search submit, ending the typing where the keyboard is on the screen; Send submits and keeps the
  * typing; Next submits nothing and moves the focus on to the next field, typed in at once where the keyboard is on the
  * screen. */
class FieldReturnSpec extends FxSpec {
  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  // a form of three fields, one under another, what each submits counted; `remote` the keyboard on the screen
  private def form[T](remote: Boolean)(test: (TextInput, TextInput, TextInput, () => List[String]) => T): T = {
    val was = fx(everyui.render.Host.args)
    if (remote) fx(everyui.render.Host.args = was + ("remote" -> "true"))
    var submitted = List.empty[String]
    val (first, second, third) = fx {
      ui.children.clear()
      Focus.focused @= None
      val first = new TextInput("First")
      val second = new TextInput("Second")
      val third = new TextInput("Third")
      List(first, second, third).foreach(t => t.submitted.attach(v => submitted :+= t.title() + " " + v))
      val column = new Container
      column.layout @= Some(VerticalLayout(10.0))
      column.children ++= List(first, second, third)
      ui.children += column
      (first, second, third)
    }
    try test(first, second, third, () => submitted) finally fx {
      ui.children.clear()
      Focus.focused @= None
      everyui.render.Host.args = was
    }
  }

  private def focused(c: everyui.component.Component): Boolean = fx(Focus.focused().exists(_ eq c))

  // the field typed in: with a keyboard at hand the focus is the caret; with the keyboard on the screen OK starts it
  private def typeIn(t: TextInput, remote: Boolean): Unit = {
    fx(t.focus())
    if (remote) press("Enter")
    fx(t.editing()) shouldBe true
  }

  "The rule (ReturnKey)" should {
    "submit for every action but Next, which moves on" in {
      ReturnKey.actions.filter(ReturnKey.submits) shouldBe List("done", "go", "search", "send")
      ReturnKey.actions.filter(ReturnKey.movesOn) shouldBe List("next")
    }

    "end the typing for every action but Send" in {
      ReturnKey.actions.filter(ReturnKey.keepsTyping) shouldBe List("send")
      ReturnKey.actions.filter(ReturnKey.endsTyping) shouldBe List("done", "go", "search", "next")
    }
  }

  List(false, true).foreach { remote =>
    val where = if (remote) "with the keyboard on the screen" else "with a keyboard at hand"

    ("A field's return key, " + where) should {
      "submit for Done, Go and Search, the focus kept, the typing ended only where the keyboard is on the screen" in {
        List("done", "go", "search").foreach { action =>
          form(remote) { (first, _, _, submitted) =>
            fx(first.action @= action)
            typeIn(first, remote)
            fx(first.value @= "ada")
            press("Enter")
            submitted() shouldBe List("First ada")
            focused(first) shouldBe true
            fx(first.editing()) shouldBe !remote
          }
        }
      }

      "say what it does to the platform's field" in {
        form(remote) { (first, _, _, _) =>
          fx(first.field.map(_.action())) shouldBe Some("done")
          fx(first.action @= "next")
          fx(first.field.map(_.action())) shouldBe Some("next")
        }
      }

      "submit for Send and keep the typing" in {
        form(remote) { (first, _, _, submitted) =>
          fx(first.action @= "send")
          typeIn(first, remote)
          fx(first.value @= "hello")
          press("Enter")
          submitted() shouldBe List("First hello")
          focused(first) shouldBe true
          fx(first.editing()) shouldBe true
          // and again, the next message
          fx(first.value @= "again")
          press("Enter")
          submitted() shouldBe List("First hello", "First again")
          fx(first.editing()) shouldBe true
        }
      }

      "move the focus on for Next, submitting nothing, the next field typed in" in {
        form(remote) { (first, second, third, submitted) =>
          fx {
            first.action @= "next"
            second.action @= "next"
          }
          typeIn(first, remote)
          fx(first.value @= "ada")
          press("Enter")
          submitted() shouldBe Nil
          focused(second) shouldBe true
          fx((first.editing(), second.editing())) shouldBe ((false, true))
          press("Enter")
          focused(third) shouldBe true
          fx((second.editing(), third.editing())) shouldBe ((false, true))
          // the last field's Done submits
          fx(third.value @= "lovelace")
          press("Enter")
          submitted() shouldBe List("Third lovelace")
        }
      }

      "end the typing for Next with nothing after it to go on to, submitting nothing" in {
        val was = fx(everyui.render.Host.args)
        if (remote) fx(everyui.render.Host.args = was + ("remote" -> "true"))
        var submitted = List.empty[String]
        val only = fx {
          ui.children.clear()
          Focus.focused @= None
          val only = new TextInput("Only")
          only.action @= "next"
          only.submitted.attach(v => submitted :+= v)
          ui.children += only
          only
        }
        try {
          typeIn(only, remote)
          press("Enter")
          submitted shouldBe Nil
          focused(only) shouldBe true
          fx(only.editing()) shouldBe !remote
        } finally fx {
          ui.children.clear()
          Focus.focused @= None
          everyui.render.Host.args = was
        }
      }

      "not submit an idle field: Enter there starts its typing where the keyboard is on the screen" in {
        if (remote) form(remote) { (first, _, _, submitted) =>
          fx(first.focus())
          fx(first.editing()) shouldBe false
          press("Enter")
          fx(first.editing()) shouldBe true
          submitted() shouldBe Nil
        }
        else succeed
      }
    }
  }

  "A search field" should {
    "say Search on its keyboard's return key" in {
      val search = fx(new SearchField())
      fx(search.children().collectFirst { case i: everyui.component.InputView => i.action() }) shouldBe Some("search")
    }
  }
}
