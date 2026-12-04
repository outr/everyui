package everyui.kit

import everyui.component.{Container, InputView, MaterialIconView, TextInput, TextView}
import everyui.component.types.{Autofill, Semantics, TextDirection}
import everyui.event.{Key, KeyEvent}
import everyui.font.MaterialIcon
import everyui.list.ListRow
import everyui.render.Platform
import everyui.seam.Policy
import everyui.theme.{Icons, Theme}
import reactify.*

/** A search box on one line, `SearchField.height` tall: a magnifier (or `glyph`) at its start, what it holds (or
  * `placeholder`, faint, while it is empty) and, once it holds something, a × that empties it. Escape empties it too;
  * an empty one lets Escape go on to the screen (Back). `value` is what it holds, both ways; Enter fires `submitted`. It
  * is one stop for the focus, whose edge it lights: the × is the pointer's, Escape the keys'.
  *
  * Where the platform has a text field of its own (a browser, a desktop, a phone) the words are typed into that, the
  * caret there as the focus arrives where a keyboard is at hand, and on Enter or a tap where the keyboard is on the
  * screen. Where it has none (a Roku, an Apple TV) Enter or a click asks the platform's keyboard for the words
  * (`Platform.editField`), and what is typed while it has the focus (a Roku's phone app: `Container.typeInto`) goes
  * straight in. The up and down arrows are not the field's: Down goes on to what is under it (a list).
  *
  * {{{
  *   val search = new SearchField()
  *   search.value.attach(words => results @= find(words))
  *   search.exitFocus(Key.ArrowDown, list)
  * }}} */
class SearchField(hint: String = everyui.i18n.Words.search, width: Double = 320.0,
                  glyph: MaterialIcon = MaterialIcon.Search) extends Container {
  val value: Var[String] = own(Var(""))
  /** What it says while empty. */
  val placeholder: Var[String] = own(Var(hint))
  val submitted: Channel[String] = Channel[String]
  /** Whether the caret is in it. */
  val editing: Var[Boolean] = own(Var(false))
  /** Holds words meant as they are typed (a pattern, a path, an identifier), never spell-checked, corrected or
    * capitalized (`InputView.literal`). */
  val literal: Var[Boolean] = own(Var(false))
  /** Holds digits (a PIN, a code), on a phone's number pad rather than its letters (`InputView.numeric`). */
  val numeric: Var[Boolean] = own(Var(false))
  /** Which way its words run (`InputView.direction`): by default the app's, left to right where `literal`. */
  val direction: Var[TextDirection] = own(Var(TextDirection.Inherit))
  /** What it asks for, so the platform's autofill and a password manager know (`Autofill`): None says nothing, which
    * is the app's `Autofill.fallback`; `Some(Autofill.Off)` holds it out of them. */
  val autofill: Var[Option[Autofill]] = own(Var(None))

  // the sizes it is drawn at (`SearchField.defaults.look`), read as it is made
  private val fieldLook: SearchFieldLook = SearchField.defaults.look()
  private val native = Platform.nativeInput()
  private val direct = Platform.keyboardSupport()
  // the platform's field, where there is one: its focus taken again (`refocus`)
  private var platformField: Option[InputView] = None
  private val icon = new MaterialIconView(glyph, fieldLook.glyph)
  icon.color := Theme.muted()
  private val clear = new MaterialIconView(Icons.close(), fieldLook.glyph)
  clear.color := Theme.muted()
  clear.visible := value().nonEmpty
  clear.tooltip := everyui.i18n.Words.clear
  clear.semantics := Semantics.button(everyui.i18n.Words.clear)
  clear.tapSlop @= true
  clear.event.click.attach { e =>
    e.consume()
    empty()
  }

  focusable @= true
  clickFocus @= true
  radius @= fieldLook.corner
  size.width @= width
  size.height @= fieldLook.height
  borderWidth := (if (focused()) 2.0 else 1.0)
  borderColor := (if (focused()) Theme.accent() else Theme.edge())
  backgroundColor := (if (focused()) Theme.controlLit() else Theme.raised())
  semantics @= Semantics("search")

  // the words' room: past the magnifier, short of the ×
  private val wordsWidth: Val[Double] = own(Val(math.max(20.0, size.width() - fieldLook.lead - fieldLook.trail)))
  icon.position.left := ListRow.along(fieldLook.glyphInset, fieldLook.glyph, size.width())
  icon.position.top := (size.height() - icon.size.height()) / 2.0
  clear.position.left := ListRow.along(size.width() - (fieldLook.glyphInset + fieldLook.glyph), fieldLook.glyph,
    size.width())
  clear.position.top := (size.height() - clear.size.height()) / 2.0

  if (native) {
    val input = new InputView() {
      font.size @= fieldLook.points
      color := Theme.text()
      size.height @= fieldLook.line
    }
    input.size.width := wordsWidth()
    input.position.left := ListRow.along(fieldLook.lead, wordsWidth(), size.width())
    input.position.top := (size.height() - fieldLook.line) / 2.0
    input.placeholder := placeholder()
    input.literal := literal()
    input.numeric := numeric()
    input.direction := direction()
    input.autofill := autofill()
    // its keyboard's return key says Search, and submits it (`everyui.text.ReturnKey`)
    input.action @= "search"
    input.semantics := Semantics(label = placeholder())
    input.text.attach(v => if (value() != v) value @= v)
    value.attach(v => if (input.text() != v) input.text @= v)
    focused.attach(f => if (direct || !f) editing @= f)
    editing.attach(e => input.node.focusInput(e))
    input.node.onInputFocus { () =>
      focus()
      editing @= true
    }
    input.node.onInputDone(() => editing @= false)
    event.click.attach(_ => editing @= true)
    children ++= List(icon, input, clear)
    platformField = Some(input)
  } else {
    val shown = new TextView {
      content := (if (value().isEmpty) placeholder() else value())
      color := (if (value().isEmpty) Theme.muted() else Theme.text())
      font.size @= fieldLook.points
    }
    shown.maxWidth := wordsWidth()
    // a field is a line tall: what it shows is cut short at its end
    shown.textOverflow @= everyui.component.types.TextOverflow.Ellipsis
    shown.position.left := ListRow.along(fieldLook.lead, shown.size.width(), size.width())
    shown.position.top := (size.height() - shown.size.height()) / 2.0
    event.click.attach(_ => Platform.editField(placeholder(), value(), false,
      Autofill.resolve(autofill()).map(Autofill.token).getOrElse(""), numeric(), v => {
      value @= v
      submitted @= v
    }))
    children ++= List(icon, shown, clear)
    // typed straight in as well, where something types without the platform's keyboard (a Roku's phone app, its voice
    // entry): after the words, Backspace taking off the last, Enter submitting
    typeInto(everyui.focus.TextEntry(value, () => submitted @= value()))
  }
  /** Its keys (`SearchField.keys`), to rebind, unbind or add to here alone: heard as they come to it, and left to go on
    * (Escape kept while it holds something, as `keepsEvent` says). */
  lazy val keys: everyui.seam.Keys[SearchField] = SearchField.keys.derive()
  event.key.down.attach(k => keys.find(k, this).foreach(f => f()))

  /** Emptied, as the × and Escape empty it, the caret kept in it. */
  def empty(): Unit = {
    value @= ""
    if (!focused()) focus()
    if (native && direct) editing @= true
  }

  /** All of what it holds chosen as the caret arrives in it, by Tab, a click or a tap (`InputView.selectOnFocus`), as a
    * browser's address bar does. A second click places the caret, and a drag chooses a range. Off by default; where the
    * platform has no field of its own (a Roku, an Apple TV) it changes nothing. */
  lazy val selectOnFocus: Var[Boolean] = {
    val on = own(Var(false))
    platformField.foreach(input => on.attach(s => input.selectOnFocus @= s))
    on
  }

  /** All of what it holds chosen, so what is typed next replaces it (`InputView.selectAll`); where the platform has no
    * field of its own (a Roku, an Apple TV), nothing, its words being edited in the platform's keyboard. */
  def selectAll(): Unit = platformField.foreach(_.selectAll())

  override private[everyui] def refocus(): Unit = platformField.foreach(_.retake(editing, direct))

  /** Escape is its own while it holds something (it empties it); empty, Escape goes on. Back while typing on a keyboard
    * on the screen is its own too: it ends the typing. */
  override def keepsEvent(e: KeyEvent): Boolean =
    (e.key == Key.Escape && value().nonEmpty) || (typingOnScreen && TextInput.backs(e.key))

  // typed in on a keyboard on the screen, a remote's
  private def typingOnScreen: Boolean = native && !direct && editing()

  /** Being edited, it types Enter and the keys that move along its line (the platform's field has them); the up and
    * down arrows move the focus on. */
  override def typesEvent(e: KeyEvent): Boolean =
    native && editing() && (e.key == Key.Enter || e.key == Key.ArrowLeft || e.key == Key.ArrowRight ||
      e.key == Key.Space || e.key == Key.Backspace)

  override def takesTyping: Boolean = true

  override def kind: String = "SearchField"
}

object SearchField {
  private def command(id: String, word: String, chords: String*)(run: SearchField => Option[() => Unit]): everyui.seam.KeyCommand[SearchField] =
    new everyui.seam.KeyCommand[SearchField](id, () => everyui.i18n.Words(word), chords.toList.map(everyui.keymap.Chord.parse), run)

  /** Every search field's keys (`everyui.seam.Keys`), heard as they come and left to go on: being typed in, Enter
    * submits ("search.submit"; typed on a keyboard on the screen, a remote's, it ends the typing first), and there Up,
    * Down, Back and Escape end the typing ("search.endTyping"); elsewhere Escape empties it ("search.clear"). */
  val keys: everyui.seam.Keys[SearchField] = everyui.seam.Keys[SearchField](
    command("search.submit", "keys.send", "Enter", "Shift+Enter", "Primary+Enter", "Alt+Enter")(s =>
      if (!s.native || !s.editing()) None
      else Some(() => {
        if (!s.direct) s.editing @= false
        s.submitted @= s.value()
      })),
    command("search.endTyping", "keys.close", "ArrowUp", "ArrowDown", "Escape", "Back", "BrowserBack", "GoBack", "XF86Back")(s =>
      if (s.native && !s.direct && s.editing()) Some(() => s.editing @= false) else None),
    command("search.clear", "keys.clearChoice", "Escape")(s =>
      if (s.value().nonEmpty && (s.direct || !s.native)) Some(() => s.value @= "") else None))

  /** How tall it is: one line. */
  val height: Double = 34.0
  /** The room before the words (the magnifier) and after them (the ×). */
  val lead: Double = 36.0
  val trail: Double = 34.0

  object defaults {
    /** The sizes every search field is drawn at (`SearchFieldLook`): EveryUI's own under the app's tokens, followed as
      * they change, until the app gives its own. */
    val look: Policy[SearchFieldLook] = new Policy(SearchFieldLook.fromTokens)
  }
}
