package everyui.component

import everyui.chat.{Completion, CompletionPopup, CompletionRowCtx}
import everyui.component.types.{Autofill, PasteAction, Semantics, TextDirection}
import everyui.event.Key
import everyui.file.PickedFile
import everyui.render.Platform
import everyui.text.{CompletionList, CompletionSource, EmojiTyping, FieldCompletion}
import everyui.theme.Theme
import reactify.*

/** A labelled text field, `width` wide (bind `size.width` to follow a form): its label in the corner, what it holds
  * under it, and an edge that lights with the focus. `value` is what it holds, both ways; Return while typing in it (a
  * keyboard's, a remote's Enter, a phone keyboard's action key) fires `submitted`, or for an `action` of "next" moves
  * the focus on to the next field. `invalid` ("Enter an email address") marks what it holds wrong: its edge and its
  * label in the theme's danger, and a screen reader told so and why.
  *
  * Where the platform has a text field of its own (a browser, a desktop, a phone) the field is that. With a keyboard at
  * hand the focus moving onto it puts the caret there. Where the keyboard is on the screen (a TV remote, a phone) the
  * focus only lights the field, and Enter or a tap starts `editing` and brings the keyboard up, so moving across a form
  * never opens it; the keyboard's return key (Done, Search, Go) or Back ends it, and so do Up and Down, which then
  * move the focus on. Where it has none (a Roku, an Apple TV) the field shows its value, and Enter or a click asks the platform's keyboard for a
  * new one (`Platform.editText`); what is typed while it has the focus (a Roku's phone app, its voice entry:
  * `Container.typeInto`) goes straight in. */
class TextInput(label: String, secure: Boolean = false, width: Double = 320.0) extends Container {
  val value: Var[String] = own(Var(""))
  /** What the label says; bind it to change it (a language change, say). */
  val title: Var[String] = own(Var(label))
  val submitted: Channel[String] = Channel[String]
  /** What its return key says it does, and does (`InputView.action`, `everyui.text.ReturnKey`): "done", the default,
    * "go" and "search" submit it, its typing ended where the keyboard is on the screen; "send" submits it and leaves
    * it typed in, the keyboard kept up for the next; "next" submits nothing and moves the focus on to the next field
    * (Tab's way), which takes the keyboard where it is on the screen. Return on a keyboard, Enter on a remote, a
    * phone's action key and the platform's keyboard's OK where there is no field of its own (a Roku, an Apple TV) all
    * do it. */
  val action: Var[String] = own(Var("done"))
  /** Whether the caret is in it. */
  val editing: Var[Boolean] = own(Var(false))
  /** What it asks for, so the platform's autofill and a password manager can fill it (`Autofill`); None says nothing. */
  val autofill: Var[Option[Autofill]] = own(Var(None))
  /** A username field that also offers the site's passkeys in its autofill (`InputView.passkey`). */
  val passkey: Var[Boolean] = own(Var(false))
  /** Which of a form's groups it belongs to ("shipping", "billing": `InputView.section`). */
  val section: Var[String] = own(Var(""))
  /** Holds text meant as it is typed (a path, a command, code), never spell-checked, corrected or capitalized
    * (`InputView.literal`). */
  val literal: Var[Boolean] = own(Var(false))
  /** Holds digits (a PIN, a code), on a phone's number pad rather than its letters (`InputView.numeric`). */
  val numeric: Var[Boolean] = own(Var(false))
  /** Which way its words run (`InputView.direction`): by default the app's, left to right where `literal`. */
  val direction: Var[TextDirection] = own(Var(TextDirection.Inherit))
  /** Its name to autofill and password managers (`InputView.fieldName`); empty, it is named by its hint. */
  val fieldName: Var[String] = own(Var(""))
  /** Shows `value`, to be focused, chosen and copied, but not changed (`InputView.readOnly`); where the platform has
    * no field of its own (a Roku, an Apple TV) Enter or a click asks for no new value. */
  val readOnly: Var[Boolean] = own(Var(false))
  /** What a paste becomes before it lands (`InputView.pasted`); None lets it land. */
  val pasted: Var[Option[String => PasteAction]] = own(Var(None))
  /** Where a paste's pictures and files go (`InputView.pastedFiles`); None takes none. */
  val pastedFiles: Var[Option[PickedFile => Unit]] = own(Var(None))
  /** What a picture pasted with no name of its own is called (`InputView.pasteName`): the app's
    * `InputView.defaults.pasteName` until it is set. Where the platform has no field of its own nothing is pasted, and
    * what it is set to is kept by nothing. */
  def pasteName: everyui.seam.Policy[(String, Long) => String] = platformField.map(_.pasteName)
    .getOrElse(new everyui.seam.Policy[(String, Long) => String](InputView.defaults.pasteName()))
  /** Where what is typed in it is completed from (`CompletionSource`): the piece being typed (the whole field, or what
    * lies between its separators) asked about as it changes, and the answers listed under the field, Down and Up
    * moving through them, Enter, Tab, a click or a tap putting the lit one in the piece's place (heard on `completed`),
    * and Escape closing the list alone. None, the default, offers nothing. Only where the platform has a field of its
    * own (a browser, a desktop, a phone): a remote has no typing to complete. */
  val completions: Var[Option[CompletionSource]] = own(Var(None))
  /** The completion chosen from its list, once it is in the field. */
  val completed: Channel[Completion] = Channel[Completion]
  /** Whether an emoji's name typed between colons (`:tada:`) becomes the emoji as its closing colon is typed, with a
    * list of the emoji whose names start with what follows a colon, after two letters, as completions are listed; and
    * a Backspace straight after one puts the name back (`everyui.text.TextArea.emojiShortcodes`). Off, the default.
    * Only where the platform has a field of its own, and never in a secret. */
  val emojiShortcodes: Var[Boolean] = own(Var(false))
  /** Whether a face typed in letters (`:)`, `;)`, `:D`, `<3`) becomes its emoji as a space is typed after it, or as the
    * field is submitted, where it stands alone as a word; a Backspace straight after puts back what was typed
    * (`everyui.text.TextArea.emoticons`). Off, the default. Only where the platform has a field of its own, and never in
    * a secret. */
  val emoticons: Var[Boolean] = own(Var(false))
  /** Whether its list of completions shows. */
  val completing: Val[Boolean] = completingNow
  private lazy val completingNow: Var[Boolean] = own(Var(false))
  /** The keys its list of completions takes while it shows (`CompletionList.keys`, every field's, which it follows), to
    * rebind, unbind or add to here alone (a code field's Tab its own): made the first time it is asked for. */
  def completionKeys: everyui.seam.Keys[CompletionList] = completionKeysMade.getOrElse {
    val k = CompletionList.keys.derive()
    completionKeysMade = Some(k)
    k
  }
  /** What its list of completions draws for each row (`CompletionPopup.row`, every list's, which it follows until given
    * its own `render`, its decorators after the app's), to replace or decorate here alone: made the first time it is
    * asked for. */
  def completionRow: everyui.seam.Part[CompletionRowCtx] = completionRowMade.getOrElse {
    val p = CompletionPopup.row.derive(this)
    completionRowMade = Some(p)
    p
  }
  // its own completion keys and rows, once asked for; every field's until then
  private var completionKeysMade: Option[everyui.seam.Keys[CompletionList]] = None
  private var completionRowMade: Option[everyui.seam.Part[CompletionRowCtx]] = None

  // a secret, or asked for as a password
  private def hidden: Boolean = secure || autofill().exists(Autofill.secret)
  private val native = Platform.nativeInput()
  /** A keyboard at hand: the focus is the caret. */
  private val direct = Platform.keyboardSupport()
  // the platform's field, where there is one: its focus taken again (`refocus`)
  private var platformField: Option[InputView] = None
  // its list of completions, made the first time it is given a source
  private var completer: Option[FieldCompletion] = None
  // emoji made as it is typed, once `emojiShortcodes` or `emoticons` is first turned on
  private var emojiTyping: Option[EmojiTyping] = None
  /** The platform's own field it wraps, where the platform has one (not a Roku's or an Apple TV's): for its caret and
    * what is chosen in it (`InputView.selection`, `select`, `replace`, `selected`). */
  def field: Option[InputView] = platformField

  /** All of what it holds chosen as the caret arrives in it, by Tab, a click or a tap (`InputView.selectOnFocus`): an
    * address to be replaced rather than added to. A second click places the caret, and a drag chooses a range. Off by
    * default; where the platform has no field of its own (a Roku, an Apple TV) it changes nothing. */
  lazy val selectOnFocus: Var[Boolean] = {
    val on = own(Var(false))
    platformField.foreach(input => on.attach(s => input.selectOnFocus @= s))
    on
  }

  /** All of what it holds chosen, so what is typed next replaces it (`InputView.selectAll`); where the platform has no
    * field of its own (a Roku, an Apple TV), nothing, its words being edited in the platform's keyboard. */
  def selectAll(): Unit = platformField.foreach(_.selectAll())
  // its room, its corner and its words' sizes (`Theme.density`, `Theme.shape`'s field, `Theme.typeScale`), read as it
  // is made: the words set in from its start, the caption above the value
  private val inset: Double = Theme.density().of(14.0)
  private val valueTop: Double = Theme.density().of(26.0)
  private val valuePoints: Double = Theme.typeScale().size(Theme.typeScale().body, 16.0)
  private val caption = new TextView {
    content := title()
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.0)
    color := (if (TextInput.this.invalid().nonEmpty) Theme.dangerText()
      else if (TextInput.this.focused()) Theme.accentText() else Theme.muted())
    position.left @= inset
    position.top @= Theme.density().of(7.0)
    // as wide as the field, so the label starts where the reading direction does
    size.width := TextInput.this.size.width() - inset * 2.0
  }

  focusable @= true
  clickFocus @= true
  radius @= Theme.shape().corner(Theme.shape().field, 10.0)
  size.width @= width
  size.height @= Theme.density().of(56.0)
  borderWidth := (if (focused()) 2.5 else 1.0)
  borderColor := (if (invalid().nonEmpty) Theme.danger() else if (focused()) Theme.accent() else Theme.edge())
  backgroundColor := (if (focused()) Theme.controlLit() else Theme.raised())

  if (native) {
    val input = new InputView(secure) {
      font.size @= valuePoints
      color := Theme.text()
      position.left @= inset
      position.top @= valueTop
      size.width := TextInput.this.size.width() - inset * 2.0
      size.height @= Theme.density().of(22.0)
    }
    input.autofill := autofill()
    input.passkey := passkey()
    input.section := section()
    input.fieldName := fieldName()
    input.readOnly := readOnly()
    input.literal := literal()
    input.numeric := numeric()
    input.direction := direction()
    // the keyboard's return key says what it does
    input.action := action()
    input.pasted := pasted()
    input.pastedFiles := pastedFiles()
    // named by its label, which is drawn beside it rather than being its own; a combo box where it offers completions,
    // saying whether their list shows
    input.semantics := Semantics(if (completions().nonEmpty) "combobox" else "", label = title(),
      expanded = if (completions().nonEmpty) Some(completing()) else None)
    // and described as it is, since the focus a screen reader follows is the platform's field
    input.accessibleDescription := accessibleDescription()
    // and said to be wrong, and why, on the field a screen reader is on
    input.invalid := invalid()
    // and labelled by its label, where a reader relates the two
    input.labelledBy @= Some(caption)
    input.text.attach(v => if (value() != v) emojiTyping match {
      case Some(t) => t.typed(v)
      case None => value @= v
    })
    value.attach(v => if (input.text() != v) input.text @= v)
    focused.attach(f => if (direct || !f) editing @= f)
    editing.attach(e => input.focusInput(e))
    input.node.onInputFocus { () =>
      focus()
      editing @= true
    }
    input.node.onInputDone(() => editing @= false)
    event.click.attach(_ => editing @= true)
    // a key the list of completions takes (Enter choosing from it) is not the field's. Typed on a keyboard on the
    // screen (a remote's: `direct` false), Enter or the keyboard's Done ends the typing before submitting, and Up, Down
    // and Back end it, the field keeping the focus: Up and Down then move it on, as from any component, and Back goes
    // no further
    // (its keys, `TextInput.keys`, heard as they come and left to go on, the platform's field typing Enter)
    event.key.down.attach(k => if (!completer.exists(_.key(k))) keys.find(k, this).foreach(f => f()))
    // its list of completions made the first time it is given a source or completes emoji names, and emoji made as it
    // is typed the first time either is turned on
    def completerOn(): Unit = if (completer.isEmpty && (completions().nonEmpty || emojiShortcodes()))
      completer = Some(new FieldCompletion(this, input, value, editing, completions, completingNow, completed,
        valuePoints, () => title(), () => completionKeysMade.getOrElse(CompletionList.keys),
        () => completionRowMade.getOrElse(CompletionPopup.row), () => emojiShortcodes() && !hidden && !readOnly()))
    def emojiOn(): Unit = if (emojiTyping.isEmpty && (emojiShortcodes() || emoticons()))
      emojiTyping = Some(new EmojiTyping(value, Some(input), () => emojiShortcodes() && !hidden && !readOnly(),
        () => emoticons() && !hidden && !readOnly()))
    completions.attach(_ => completerOn())
    emojiShortcodes.attach { _ =>
      completerOn()
      emojiOn()
    }
    emoticons.attach(_ => emojiOn())
    children ++= List(caption, input)
    platformField = Some(input)
  } else {
    val shown = TextView.bound(if (hidden) TextInput.mask(value().length) else value(), valuePoints)
    shown.position.left @= inset
    shown.size.width := size.width() - inset * 2.0
    shown.position.top @= valueTop
    event.click.attach(_ => if (!readOnly())
      Platform.editField(title(), value(), hidden, Autofill.resolve(autofill()).map(Autofill.token).getOrElse(""),
        numeric(), v => {
        value @= v
        // the keyboard's OK is its return key: submitted, or the focus moved on for "next"
        returned()
      }))
    children ++= List(caption, shown)
    // typed straight in as well, where something types without the platform's keyboard (a Roku's phone app, its voice
    // entry): after the words, Backspace taking off the last, Enter as the return key
    typeInto(new everyui.focus.TextEntry {
      def typed(s: String): Unit = if (!readOnly()) value @= value() + s
      def erase(): Unit = if (!readOnly() && value().nonEmpty) value @= value().substring(0, value().length - 1)
      def enter(): Unit = returned()
    })
  }

  /** Its return key, as `action` says (`everyui.text.ReturnKey`): for "next" the focus moved on to the next field,
    * which takes the keyboard where it is on the screen; else what it holds submitted, its typing ended first where the
    * keyboard is on the screen, unless the action keeps it typed in ("send"). */
  private[everyui] def returned(): Unit = {
    val said = action()
    if (everyui.text.ReturnKey.movesOn(said)) onward()
    else {
      if (native && !direct && !everyui.text.ReturnKey.keepsTyping(said)) editing @= false
      // a face it ends with made its emoji first, as a message sent is
      emojiTyping.foreach(_.send())
      submitted @= value()
    }
  }

  // the focus moved on to the next thing that takes it, as Tab moves it; a field there typed in at once where the
  // keyboard is on the screen, as a phone's Next goes on to the next field with its keyboard up. With a keyboard at
  // hand the focus arriving puts the caret there already, and where the platform has no field of its own it is only lit
  private def onward(): Unit = {
    val focus = window.focus
    focus.next()
    var begun = false
    focus.focused().foreach {
      case next: TextInput =>
        if ((next ne this) && next.native && !next.direct && !next.readOnly()) {
          next.editing @= true
          begun = true
        }
      case _ => ()
    }
    // nothing after it that types: its own typing ends, where the focus stayed on it (the form's only field)
    if (!begun && native && !direct && focused()) editing @= false
  }

  /** Its keys (`TextInput.keys`), to rebind, unbind or add to here alone: heard as they come to it, and left to go on
    * (Enter to the platform's field, Up and Down to move the focus on). */
  lazy val keys: everyui.seam.Keys[TextInput] = TextInput.keys.derive()

  override private[everyui] def refocus(): Unit = platformField.foreach(_.retake(editing, direct))

  /** The keys its list of completions takes while it shows (`CompletionKey`): Down, Up, Enter, Tab and Escape, and
    * Shift+Delete where the lit row has an action that removes it. */
  override def keepsEvent(e: everyui.event.KeyEvent): Boolean = completer.exists(_.keeps(e)) || super.keepsEvent(e) ||
    // and Back while typing on a keyboard on the screen, which ends the typing rather than leaving the screen
    (native && !direct && editing() && TextInput.backs(e.key))

  override def dispose(): Unit = {
    completer.foreach(_.dispose())
    completer = None
    super.dispose()
  }

  /** A field being edited types Enter and the keys that move along its line, which go on to the platform's field (kept
    * from it, as they were, Backspace deleted nothing and the arrows moved no caret); the rest still move the focus. With
    * a keyboard at hand (a browser, a desktop) the up and down arrows are the field's too, as they are in any text field
    * there, and where the browser's or a password manager's autofill menu under the field is worked by them; Tab moves
    * on. One that is only focused types nothing, so Enter clicks it, which starts editing. */
  override def typesEvent(e: everyui.event.KeyEvent): Boolean =
    native && editing() && (e.key == Key.Enter || e.key == Key.ArrowLeft || e.key == Key.ArrowRight || e.key == Key.Space ||
      e.key == Key.Backspace || (direct && (e.key == Key.ArrowUp || e.key == Key.ArrowDown)))

  override def takesTyping: Boolean = true
}

object TextInput {
  private def command(id: String, word: String, chords: String*)(run: TextInput => Option[() => Unit]): everyui.seam.KeyCommand[TextInput] =
    new everyui.seam.KeyCommand[TextInput](id, () => everyui.i18n.Words(word), chords.toList.map(everyui.keymap.Chord.parse), run)

  /** Every field's keys while it is typed in (`everyui.seam.Keys`), heard as they come and left to go on: Enter is its
    * return key ("input.submit", `TextInput.action`: it submits, typed on a keyboard on the screen, a remote's or a
    * phone's, ending the typing first unless the action is "send"; for "next" it moves the focus on to the next field
    * instead), and there Up, Down, Back and Escape end the typing, the field keeping the focus ("input.endTyping": Up
    * and Down then move it on, and Back goes no further). A key its list of completions takes is not heard. */
  val keys: everyui.seam.Keys[TextInput] = everyui.seam.Keys[TextInput](
    command("input.submit", "keys.send", "Enter", "Shift+Enter", "Primary+Enter", "Alt+Enter")(t =>
      if (!t.editing()) None
      else Some(() => t.returned())),
    command("input.endTyping", "keys.close", "ArrowUp", "ArrowDown", "Escape", "Back", "BrowserBack", "GoBack", "XF86Back")(t =>
      if (!t.direct && t.editing()) Some(() => t.editing @= false) else None))

  /** Whether `key`, heard while a field is typed in on a keyboard on the screen (a remote's), ends the typing: Up and
    * Down, which go on to move the focus, and Back (`backs`). Left and Right stay the caret's. */
  def endsTyping(key: Key): Boolean = key == Key.ArrowUp || key == Key.ArrowDown || backs(key)

  /** Whether `key` is Back, which while typing on a keyboard on the screen ends the typing and goes no further. */
  def backs(key: Key): Boolean = key == Key.Back || key == Key.Escape

  /** A field `width` wide whose label follows what it reads, bound both ways to `value`; Enter in it runs `submit`. */
  def bound(label: => String, value: Var[String], secure: Boolean = false, width: Double = 320.0)
           (submit: => Unit): TextInput = {
    val input = new TextInput("", secure, width)
    input.title := label
    input.value @= value()
    input.value.attach(v => if (value() != v) value @= v)
    value.attach(v => if (input.value() != v) input.value @= v)
    input.submitted.attach(_ => submit)
    input
  }

  /** `length` dots: a secret shown without being shown. */
  def mask(length: Int): String = {
    var dots = ""
    var i = 0
    while (i < length) {
      dots = dots + "•"
      i += 1
    }
    dots
  }
}
