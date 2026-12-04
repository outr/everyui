package everyui.app

import everyui.component.{Button, Column, Container, InputView, ScrollContainer, TextInput}
import everyui.component.types.{Autofill, Semantics}
import everyui.render.Platform
import everyui.text.TextArea
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** The platform's own text fields, as a person types in them (tvos/iosInputCheck: an iPhone's, through XCTest): a page
  * that scrolls, holding a name (plain words, submitted with the keyboard's return key), an email address (its
  * keyboard, its return key Next, which moves on to the PIN with the keyboard up and submits nothing:
  * `TextInput.action`), a PIN (hidden, on the number pad), "Edit name" (the app giving the name field the keyboard,
  * `focusInput(true)`), "Stop typing" (the focus moved off, which takes the keyboard away), a search box made as
  * NaboTV's DeviceField is (a bare InputView in a box the focus stops on, its return key "search" heard as its action,
  * `onInputAction`), and, at the foot of the screen where the keyboard comes up over it, a box of lines that grows.
  * What reaches the app is logged, a line each:
  *
  *   [ui] fields: native true on IOS
  *   [ui] fields: name editing true
  *   [ui] fields: name=Ann
  *   [ui] fields: name selected 3-3
  *   [ui] fields: name submitted Ann
  *   [ui] fields: pin editing true                (the email address's Next)
  *   [ui] fields: search done
  *   [ui] fields: search action dune
  *   [ui] fields: notes=one|two|three|four|five   (its line breaks as |)
  *
  * Where the platform has no field of its own (an Apple TV, a Roku) the first line says so ("native false") and the
  * fields ask the platform's keyboard for their words when pressed, as ever. */
object FieldsDemo {
  def run(): Unit = {
    Platform.log("fields: native " + Platform.nativeInput().toString + " on " + Platform.kind.toString)

    val name = new TextInput("Name")
    name.value.attach(v => note("name=" + v))
    name.submitted.attach(v => note("name submitted " + v))
    name.editing.attach(e => note("name editing " + e.toString))
    name.field.foreach(_.selected.attach(r => note("name selected " + r.start.toString + "-" + r.end.toString)))

    val email = new TextInput("Email")
    email.autofill @= Some(Autofill.Email)
    // Next on its keyboard goes on to the PIN, submitting nothing (logged were it to)
    email.action @= "next"
    email.value.attach(v => note("email=" + v))
    email.submitted.attach(v => note("email submitted " + v))

    val pin = new TextInput("PIN", secure = true)
    pin.numeric @= true
    pin.value.attach(v => note("pin=" + v))
    pin.editing.attach(e => note("pin editing " + e.toString))

    val edit = new Button("Edit name", () => {
      name.focus()
      name.editing @= true
    })
    // the focus taken off every field, which takes the keyboard away from the one typed in (`focusInput(false)`)
    val stop = new Button("Stop typing", () => {
      note("stop")
      everyui.focus.Focus.focused @= None
    })

    val notes = new TextArea(placeholder = "Notes", width = 320.0, grow = true)
    notes.value.attach(v => note("notes=" + v.replace("\n", "|")))
    notes.editing.attach(e => note("notes editing " + e.toString))

    val column = Column(12.0)(name, email, pin, edit, stop, searchBox())
    column.position.left @= 16.0
    column.position.top @= 16.0
    // at the foot of the screen as it starts, where the keyboard comes up over it: the page, laid out above the
    // keyboard, then scrolls it back into sight
    notes.position.left @= 16.0
    notes.position.top @= math.max(520.0, ui.size.height() - 140.0)
    val page = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    page.content.children ++= List(column, notes)
    ui.children += page
  }

  private def note(line: String): Unit = Platform.log("fields: " + line)

  // a search box as NaboTV's DeviceField makes one: the platform's bare field in a box the focus stops on, a press on
  // the box giving it the keyboard, its return key ("search") heard as its action once the keyboard is put away
  private def searchBox(): Container = {
    val searching = Var(false)
    val search = new InputView
    search.placeholder @= "Search"
    search.action @= "search"
    search.semantics @= Semantics(label = "Search")
    search.font.size @= 16.0
    search.color := Theme.text()
    search.position.left @= 12.0
    search.position.top @= 11.0
    search.size.width @= 296.0
    search.size.height @= 22.0
    val box = new Container {
      focusable @= true
      clickFocus @= true
      size.width @= 320.0
      size.height @= 44.0
      radius @= 10.0
      backgroundColor := (if (focused()) Theme.controlLit() else Theme.raised())
    }
    box.children += search
    searching.attach(on => search.node.focusInput(on))
    search.node.onInputFocus { () =>
      if (!box.focused()) box.focus()
      searching @= true
    }
    search.node.onInputDone { () =>
      if (searching()) note("search done")
      searching @= false
    }
    search.node.onInputAction(() => note("search action " + search.text()))
    box.event.click.attach(_ => searching @= true)
    box.focused.attach(on => if (!on && searching()) searching @= false)
    box
  }
}
