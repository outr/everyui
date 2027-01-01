package everyui.component

import everyui.component.feature.FontFeature
import everyui.component.types.{Autofill, PasteAction, Prop, TextDirection, TextRange}
import everyui.file.PickedFile
import everyui.render.{Nodes, Platform}
import everyui.seam.Policy
import reactify.*

/** The platform's own text field as a component — an `<input>`, a JavaFX `TextField`, an Android `EditText` — so
  * typing, the caret, selection, the clipboard, autofill and an input method are the platform's. `text` is what it
  * holds, both ways. A `secure` one hides what is typed; a `multiline` one is a box of lines (a `<textarea>`, where the
  * platform has one). [[TextInput]] is the field a form uses. */
class InputView(secure: Boolean = false, multiline: Boolean = false)
  extends Component(if (multiline) Nodes.textArea() else Nodes.input(secure)) {
  val text: Var[String] = own(Var(""))
  val font: FontFeature = new FontFeature(this)
  /** What it says while empty. */
  lazy val placeholder: Prop[String] = own(new Prop[String]("", p => node.setPlaceholder(p)))
  /** Shows `text`, which can be focused, chosen and copied, but takes no typing and no paste: a value to read and copy
    * (a link to share, a key). Unlike `disabled` it is in use, and it looks as it did; a screen reader hears it is
    * read-only. A Roku's and an Apple TV's fields are only their words there, so it changes nothing there.
    * {{{
    * val link = new InputView
    * link.text @= shareUrl
    * link.readOnly @= true
    * }}} */
  lazy val readOnly: Prop[Boolean] = own(new Prop[Boolean](false, r => node.setReadOnly(r)))
  /** What the keyboard's enter key says it does, where the keyboard says: "done", "search", "next", "go" or "send". */
  lazy val action: Prop[String] = own(new Prop[String]("done", a => node.setInputAction(a)))
  /** What it asks for (`Autofill`: a sign-in, a name, an email address, a phone number, an address, a card; `Off` for
    * none of these), so the platform's autofill and a password manager know to fill it, and a phone shows the keyboard
    * for it. None, the default, says nothing, and the platform guesses, unless the app says for every such field
    * (`Autofill.fallback`). A password hint hides what is typed. */
  val autofill: Var[Option[Autofill]] = own(Var(None))
  /** What it asks for in the end: `autofill`, else the app's `Autofill.fallback`. */
  val asked: Val[Option[Autofill]] = own(Val(Autofill.resolve(autofill())))
  /** A username field that also offers the site's passkeys in its autofill (the web's `webauthn`, and over an iPhone's
    * and an iPad's keyboard), while a sign-in with one waits (`Passkeys.autofill`). */
  val passkey: Var[Boolean] = own(Var(false))
  /** Which of a form's groups it belongs to where one form asks twice ("shipping", "billing", or a name of the app's):
    * the delivery address kept apart from the billing one. */
  val section: Var[String] = own(Var(""))
  /** Holds text meant as it is typed (a path, a command, an identifier, a pattern, a host, code), which the platform
    * neither checks the spelling of, corrects nor capitalizes, whatever it is filled with (`autofill` is unchanged).
    * The web and Android do as it says; the desktop checks no spelling anyway, and a Roku's and an Apple TV's keyboard
    * is the platform's own. */
  val literal: Var[Boolean] = own(Var(false))
  /** Holds digits (a PIN, a code, an amount of whole things), for which a phone shows its number pad rather than its
    * letters, whatever it is filled with: `autofill` is unchanged, so a parental PIN can be numeric and not offered a
    * text message's code (`Autofill.OneTimeCode` is numeric already), and a `secure` one stays hidden. The web says it
    * as `inputmode="numeric"`, Android as a number field (a password one where it is hidden), which keeps letters
    * out; elsewhere, and on the web, a keyboard or a paste can still type letters, so a field that must hold digits
    * alone checks them (`pasted`, the form's rules). The desktop has no keyboard of its own, and a Roku's and an
    * Apple TV's is the platform's. Its words run left to right, as a `literal` field's do. */
  val numeric: Var[Boolean] = own(Var(false))
  /** Which way its words run: by default (`TextDirection.Inherit`) the app's, except in a `literal` or `numeric` field
    * and one asking for a sign-in, an email address, a phone number, a web address or a code (`Autofill.leftToRight`),
    * whose words run left to right in every language, so "*.scala" or "name@host.com" reads as typed in Arabic too;
    * `TextDirection.Auto` runs them by their own first letter with a direction (a query in either script). The field
    * itself sits where the app's direction puts it, and while empty it reads as the app does, so its placeholder is
    * in the app's direction. A Roku's and an Apple TV's fields are only their words there, so it changes nothing
    * there. */
  val direction: Var[TextDirection] = own(Var(TextDirection.Inherit))
  /** Which way its words run in the end: `direction`, else left to right where `literal` or `asked` says so, and the
    * app's while it is empty. */
  val runs: Val[TextDirection] = own(Val {
    val chosen = if (direction() != TextDirection.Inherit) direction()
      else if (literal() || numeric() || asked().exists(Autofill.leftToRight)) TextDirection.LeftToRight
      else TextDirection.Inherit
    if (text().isEmpty) TextDirection.Inherit else chosen
  })
  /** Its name to autofill and password managers, the same on every visit ("email", "login-password"); empty, it is
    * named by its hint. */
  val fieldName: Var[String] = own(Var(""))
  /** What a paste becomes, asked with the words on the clipboard before they land: the keyboard's paste, the context
    * menu's, and a phone keyboard's where it says it is pasting (`PasteAction`: they land, other words in their place,
    * or nothing). None, the default, lets every paste land. A Roku and an Apple TV have no pasting, so it is never
    * asked there. */
  val pasted: Var[Option[String => PasteAction]] = own(Var(None))
  /** Where the pictures and files of a paste go, each handed over as a dropped file is (`PickedFile`): a picture copied
    * from a screenshot tool or an image viewer, a file copied in a file manager, and on Android a picture a keyboard
    * inserts (its GIFs and stickers). A picture with no name of its own (a screenshot, a bitmap copied, a keyboard's
    * sticker) is named as `pasteName` says, "Pasted image 2026-11-30 at 13.05.12.png" by default. The clipboard's
    * words, where it holds some beside them, still paste as words (`pasted` asked about them as ever). None, the default, takes no pictures or
    * files, and a paste of them does what the platform's field does with one (nothing, in a plain field). The web
    * reads them from the paste event, the desktop from JavaFX's clipboard (a picture encoded as a PNG), Android from
    * a paste of a `content:` address and a keyboard's content (`commitContent`); a Roku and an Apple TV have none. A
    * read-only field takes none. */
  val pastedFiles: Var[Option[PickedFile => Unit]] = own(Var(None))
  // this field's own `pasteName`, made only once it is asked for
  private var naming: Policy[(String, Long) => String] = null
  /** What a picture pasted with no name of its own is called, from its type and when it was pasted (milliseconds since
    * the epoch): the app's `InputView.defaults.pasteName` until it is set. A name the paste before it was given too
    * (another within the second) gets " (2)", " (3)" before its extension. A file copied keeps its own name.
    * {{{
    *   InputView.defaults.pasteName @= ((mime, at) => "Screenshot " + LocalClock.dateTime(at) + ".png")   // every field
    *   notes.pasteName @= ((_, _) => "sketch.png")                                                         // this one
    * }}} */
  def pasteName: Policy[(String, Long) => String] = {
    if (naming == null) naming = own(Policy.follow(InputView.defaults.pasteName))
    naming
  }

  private def hint(): Unit =
    node.setAutofill(asked().map(Autofill.token).getOrElse(""), section(), fieldName(), passkey(), literal(), numeric())

  /** Choose all of what it holds, so what is typed next replaces it (a value being changed rather than added to). */
  def selectAll(): Unit = node.selectAllInput()

  /** All of what it holds chosen as it takes the keyboard, as a browser's address bar does, so what is typed next
    * replaces it: by Tab, by the app (`focus`), or by a click or a tap on it, whose release chooses it all unless the
    * press dragged out a range of its own, which is kept. A click once it has the keyboard places the caret as ever, and
    * the keyboard given back to it (the window come back to, the field put back after it moved) chooses nothing. Off by
    * default. The web, the desktop and Android do as it says; a Roku's and an Apple TV's fields are only their words
    * there, edited in the platform's keyboard, so it changes nothing there. */
  lazy val selectOnFocus: Prop[Boolean] = own(new Prop[Boolean](false, s => node.setSelectOnFocus(s)))

  /** How far its words are scrolled from their start, down or (`across`) along their lines, in the app's units: what a
    * box of lines (`multiline`) shows of words longer or wider than it. 0 where they all show, and where the platform
    * has no field of its own (a Roku, an Apple TV), whose words do not scroll. */
  def scrolled(across: Boolean = false): Double = node.scrolled(across)
  // (the platform draws a box of lines' bar as its words overflow, and does not say that they do)
  override private[everyui] def barDown: Boolean = multiline

  /** Where the caret is, in characters from the start of `text` (where the platform has no caret, 0). */
  def caret: Int = node.getCaret()

  /** Whether an input method is still composing words in it (a phone's keyboard, the word being typed underlined),
    * not yet committed to what it holds: Android says so, an iPhone and an iPad (marked text), and the web
    * (between `compositionstart` and `compositionend`); elsewhere never. */
  def composing: Boolean = node.inputComposing()

  /** The words of the paste last heard landing in it, once, then forgotten: asked as a change to `text` is heard, to
    * tell a paste from typing (`everyui.text.EmojiTyping`, which converts only what is typed). Heard from the platform's
    * own paste, before it lands (the web's `paste` event, JavaFX's `paste`, Android's Paste and its keyboard's, Qt's
    * and UIKit's), as `pasted` is asked; a paste `pasted` stops is not kept. A Roku and an Apple TV have no pasting. */
  private[everyui] def takePaste(): Option[String] = {
    val words = pasteLanding
    pasteLanding = None
    words
  }
  private var pasteLanding: Option[String] = None

  /** The caret put at `at`, in characters from the start of `text`, nothing chosen. */
  def moveCaret(at: Int): Unit = node.setCaret(at)

  /** What is chosen now, in characters of `text` (start before end); the caret alone where nothing is. Where the
    * platform has no caret of its own (a Roku, an Apple TV), the end of the words. */
  def selection: TextRange = {
    val (a, b) = (node.getSelectionStart(), node.getSelectionEnd())
    TextRange(math.min(a, b), math.max(a, b))
  }

  /** What is chosen, followed as the person or the app changes it: by the pointer, the keys, typing, or `select`. */
  val selected: Val[TextRange] = selectedNow
  private lazy val selectedNow: Var[TextRange] = own(Var(TextRange(0, 0)))

  /** `start` to `end` chosen, in characters of `text` (kept within it). */
  def select(start: Int, end: Int): Unit = {
    val n = text().length
    node.setSelection(math.max(0, math.min(start, n)), math.max(0, math.min(end, n)))
  }

  /** `start` to `end` replaced by `words`, the caret after them: as if typed, so the platform's undo takes it back
    * where it has one (the web's, the desktop's), and `text` follows as it does typing. */
  def replace(start: Int, end: Int, words: String): Unit = {
    val n = text().length
    val from = math.max(0, math.min(math.min(start, end), n))
    val to = math.max(from, math.min(math.max(start, end), n))
    node.replaceInput(from, to, words)
  }

  /** The platform's focus taken again by the field this is the caret of (Component.refocus): at once, where it is being
    * edited (`editing`); else, with a keyboard at hand (`direct`), by editing it again. Its caret is not brought into view
    * again where it has the keyboard already: the focus is put back as the field's node moves, a page scrolling past it
    * among them, which a reveal would take back (TextAreaScrollSpec's page keys). */
  private[everyui] def retake(editing: Var[Boolean], direct: Boolean): Unit =
    if (editing()) { if (keyboardWatch != null) node.focusInput(true) else focusInput(true) }
    else if (direct) editing @= true

  // whether the platform's focus is on it, as the platform last said (`typedIn`)
  private var held = false

  /** This the platform's field of `holder`, which has the focus for it and is being typed in while `editing`: the
    * platform's focus goes with the focus layer's both ways. With a keyboard at hand (`direct`) it is edited as `holder`
    * has the focus, and not once it has gone. The platform's focus arriving by itself (a click, or handed on by the
    * platform: Qt gives it to the next field as the one that had it leaves the window) takes the focus to `holder`; where
    * the focus layer will not have it there yet, a dialog being up, it is settled a turn later (`settle`). And one put
    * out of use while it had the focus, which the platform takes its own off for, has it again as it is back in use. */
  private[everyui] def typedIn(holder: Component, editing: Var[Boolean], direct: Boolean): Unit = {
    holder.focused.attach(f => if (direct || !f) editing @= f)
    editing.attach(e => focusInput(e))
    node.onInputFocus { () =>
      held = true
      holder.focus()
      if (holder.focused()) editing @= true
      else Platform.later(() => settle(holder, editing))
    }
    node.onInputDone { () =>
      held = false
      editing @= false
    }
    disabled.attach(off => if (!off && direct) Platform.later(() =>
      if (!holder.takenApart && holder.focused()) retake(editing, direct)))
  }

  // the platform's focus on this field, whose `holder` was refused the focus as it came: the platform hands it on by
  // itself (Qt, to the next field, as what had it leaves the window) while a dialog still holds the focus layer's. Left
  // so, letters went into a field the focus layer did not have the focus on, and its keys (a composer's Right taking the
  // suggestion, Enter sending) did nothing until it was focused again. Where nothing on the screen has the focus by now,
  // `holder` has it, as the caret shows; else the platform's goes back to what does
  private def settle(holder: Component, editing: Var[Boolean]): Unit =
    if (held && !holder.takenApart && !holder.focused()) {
      val layer = holder.window.focus
      if (layer.focused().forall(c => !everyui.focus.Focus.showing(c))) holder.focus()
      if (holder.focused()) editing @= true
      else {
        node.focusInput(false)
        layer.focused().foreach(_.refocus())
      }
    }

  text.attach(v => if (node.getValue() != v) node.setValue(v))
  // (words the person typed, however they came: no double-tap of a modifier spans them, DoubleTap.typed)
  node.onValue(v => if (text() != v) {
    everyui.keymap.Keymap.taps.typed()
    text @= v
    edited()
  })

  // frames left in which the caret is brought into view again after the person's last edit (`edited`)
  private var revealLeft = 0

  // after an edit the person made in the field (typing, a new line, a paste, an undo), its caret brought into view: in
  // its own words and in every ScrollContainer it is in, by the least that shows it, nothing moved where it shows
  // (`showCaret`). Once the field has handled the edit, and again on each of the frames after (`InputView.revealFrames`),
  // since a growing box and what holds it take their new sizes as their layout comes round, which can take back a
  // scroll made while the box was still growing (as the web's rich editor follows its caret: WebRichEditor). A box of
  // lines grown to its most otherwise scrolled its words inside itself and left the caret below the window (Voidcraft's
  // email reply on Qt, 40 lines in).
  private def edited(): Unit = {
    val going = revealLeft > 0
    revealLeft = InputView.revealFrames
    if (!going) Platform.afterTurn(() => revealStep())
  }
  private def revealStep(): Unit = if (revealLeft > 0) {
    revealLeft -= 1
    showCaret()
    if (revealLeft > 0) Platform.nextFrame(() => revealStep())
  }

  // while it has the keyboard (`focusInput`), the window's height heard, and how to stop hearing it
  private var keyboardWatch: () => Unit = null

  /** The platform's keyboard given to it (`on`: the field typed in) or taken away, as `node.focusInput`; while it has it
    * its caret is brought into view (`showCaret`), at once and again as the window changes under it: a phone's keyboard
    * comes up over the foot of the screen and the app is laid out above it (an iPhone's: `Platform.screenHeight` less
    * what the keyboard covers), so a field there was otherwise left under the keyboard (tvos/iosInputCheck's notes). */
  def focusInput(on: Boolean): Unit = {
    node.focusInput(on)
    if (keyboardWatch != null) {
      keyboardWatch()
      keyboardWatch = null
    }
    if (on) {
      val root = everyui.ui
      val heard = root.size.height.attach(_ => edited())
      keyboardWatch = () => root.size.height.reactions -= heard
      // once, as it takes the keyboard: the frames after an edit (`edited`) would take back a scroll the person makes
      // straight after (a page key); the window's height changing is followed over frames, as the layout comes round
      Platform.afterTurn(() => showCaret())
    }
  }

  /** Its caret brought into view: in its own words (a box of lines'), then in every ScrollContainer it is in, outward,
    * each by the least that shows the caret's line (a field of one line: the field), at once; nothing moves where it
    * shows. Where the platform does not say where a box of lines' caret is (the web, whose browser follows it), nothing. */
  def showCaret(): Unit = {
    val box = size.height()
    val caret = node.caretLine(true)
    // its line within its box (what of its words shows is in it)
    val tall = if (caret._2 > 0.0) math.min(caret._2, box) else if (multiline) 0.0 else box
    val top = if (caret._2 > 0.0) math.max(0.0, math.min(caret._1, box - tall)) else 0.0
    // its first or last line shown with the box's edge beside it (the room round its words), less than a line: a box of
    // lines at the foot of a page was otherwise brought above an iPhone's keyboard all but its foot; only where the page
    // has to move to show the line at all (nothing moves where it shows) and the two fit in its view together
    val from = if (top < tall) 0.0 else top
    val to = if (box - (top + tall) < tall) box else top + tall
    // (a box of lines whose caret the platform does not say, the web's, which the browser follows itself: none)
    var at = if (tall > 0.0) parent() else None
    while (at.nonEmpty) {
      at.get match {
        case s: ScrollContainer =>
          if (s.horizontal) s.revealSpan(absoluteLeft, size.width())
          else s.revealSpan(absoluteTop + top, tall, Some((absoluteTop + from, to - from)))
        case _ => ()
      }
      at = at.get.parent()
    }
  }
  node.onPaste { words =>
    val answer = pasted().map(f => f(words)).getOrElse(PasteAction.Insert)
    // the words that land, kept for the change they make (`takePaste`): every platform that pastes asks this before
    // the paste lands, so the change heard next is the paste's
    pasteLanding = answer match {
      case PasteAction.Insert => Some(words)
      case PasteAction.InsertText(other) => Some(other)
      case PasteAction.Ignore => None
    }
    answer
  }
  node.onPasteFiles(() => pastedFiles().nonEmpty,
    files => pastedFiles().foreach(f => files.foreach(file => f(named(file)))))

  // a file as pasted, a picture with no name of its own named as `pasteName` says
  private def named(file: PickedFile): PickedFile = if (file.name.nonEmpty) file else {
    val f = if (naming == null) InputView.defaults.pasteName() else naming()
    file.copy(name = PickedFile.unique(f(file.mime, System.currentTimeMillis())))
  }
  node.onSelection((a, b) => {
    val now = TextRange(math.min(a, b), math.max(a, b))
    if (selectedNow() != now) selectedNow @= now
  })
  asked.attach(_ => hint())
  passkey.attach(_ => hint())
  section.attach(_ => hint())
  fieldName.attach(_ => hint())
  literal.attach(_ => hint())
  numeric.attach(_ => hint())
  runs.attach(d => node.setTextDirection(d.value))
  if (runs() != TextDirection.Inherit) node.setTextDirection(runs().value)
  // said at once where the app says for every field, so a field made after `Autofill.fallback` is set says it too
  if (asked().nonEmpty) hint()

  override def kind: String = "InputView"
}

object InputView {
  /** How many frames after an edit the caret is brought into view again (`showCaret`), as a growing box and what holds it
    * take their new sizes: as many as the web's rich editor follows it for (WebRichEditor.RevealFrames). */
  val revealFrames: Int = 8

  /** The app's values every field follows until it is given its own. */
  object defaults {
    /** What a picture pasted with no name of its own is called (`InputView.pasteName`): `PickedFile.pastedName`,
      * "Pasted image 2026-11-30 at 13.05.12.png" on the device's clock. */
    val pasteName: Policy[(String, Long) => String] =
      new Policy[(String, Long) => String]((mime, at) => PickedFile.pastedName(mime, at))
  }
}
