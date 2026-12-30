package everyui.chat

import everyui.async.Task
import everyui.component.*
import everyui.component.types.{PasteAction, Semantics, WhiteSpace}
import everyui.menu.MenuItem
import everyui.event.{Key, KeyEvent}
import everyui.file.{Files, PickedFile}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.keymap.{Chord, Command, Keymap}
import everyui.seam.KeyCommand
import everyui.kit.Toast
import everyui.layout.{FlowLayout, HorizontalLayout}
import everyui.render.Platform
import everyui.rich.FormatBar
import everyui.seam.{Action, ActionProvider, Actions, Part, Placement, Stack, StackItem}
import everyui.theme.{FocusLook, Icons, Theme}
import everyui.{Color, ui}
import reactify.*

/** Where a chat's next message is written: a box of lines that grows with them up to `maxHeight` and then scrolls,
  * the files going with it as chips, the app's own controls around it (`leading`, `trailing`), and Send. It knows
  * nothing of where a message goes: `onSend` hears each [[Draft]], and the field is empty again.
  *
  *  - '''Keys''' ([[ComposerKeys]]): Enter sends and Shift+Enter starts a new line (in a rich field's list, quote or
  *    block of code, goes on with it); where the keyboard is on the screen
  *    (`touch`) Enter starts a new line and the Send button sends. With `enterSends` off, Enter is a new line and
  *    Primary+Enter sends. An input method's Enter chooses its words and never sends. While a reply is coming (`busy`)
  *    the field can still be written in, Enter does nothing (so nothing half written goes out after a reply the person
  *    has not read), and Stop, heard by `onStop`, shows before Send, apart from it and quieter (an outline; Send is the
  *    filled one). Send never becomes Stop and never moves: it stays last, out of use (or queueing, below), and the room
  *    Stop takes is the field's. A press on Send sends or queues, never stops, whatever changed under the finger.
  *  - '''Formatting''' (`rich`, off by default): the field shows formatting as formatting (`ComposerRichField`, a
  *    [[everyui.rich.RichTextEditor]]) and the message is its Markdown, so `onSend`, the queue and a draft put back are
  *    Markdown as before. A button beside Send shows or hides its toolbar (`formatting`: bold, italic, underline,
  *    strikethrough, a link, numbered and bulleted lists, a quote, code, a block of code), which also floats over words
  *    chosen in it, and on a phone sits over the field, above the keyboard. Primary+B, I and U, Primary+Shift+X, Primary+E
  *    and Primary+K format as the toolbar does, as does Markdown typed at a line's start ("- ", "1. ", "> ", "```"); in a
  *    list, a quote or a block of code Enter still sends and Shift+Enter goes on with it (the next item, numbered or
  *    bulleted, an empty one ending the list; a new line of the code); where Enter does not send (`enterSends` off, a
  *    keyboard on the screen), Enter goes on with it. Everything else here is the same.
  *  - '''Queued messages''' (`queueWhileBusy`, off by default): while a reply comes, Enter (or Send, saying "Add to queue")
  *    puts the draft, words and files, at the end of `queue`, and the field is empty for the next. The queue shows
  *    over the field ([[DraftQueue]]), a chip for each in the order they go: the first line of its words and how many
  *    files, a handle to drag it into another place (or Alt+Up and Alt+Down), Edit (Enter or E) and Remove (Delete or
  *    Backspace). Edit takes it back into the field; what the field held goes into its place in the queue rather than
  *    being lost, and the edited message queued again goes back where it was. Up at the start of the field goes to the
  *    queue and Down from its last message, or Escape, comes back. A screen reader hears how many wait as it changes.
  *    Once `busy` falls and stays down for `queueSettle` (a fall that rises again sooner is a flicker), the composer
  *    sends the queue's next message through `onSend`, one at a time: from each `onSend` it waits for `busy` to rise
  *    and then fall again before the next, or, if it does not rise within `queueStartWait`, takes it that the message
  *    started no reply. A message sent at rest counts the same, so what is written while its reply starts is queued
  *    behind it. Stop pauses the queue (`queueAfterStop`): it waits, saying so with Resume, until it is resumed or
  *    another message is sent, which goes first. Paused, its line also has Send next (the next message only, the queue
  *    still paused), Clear queue (at once, unasked: what it takes off is in sight) and the app's `queueActions`; where
  *    they do not fit beside its words, Resume stays and the rest go, in order, into a ⋮ menu.
  *    Each chip can carry the app's own actions on its message too (`queuedActions`), before Edit and Remove.
  *  - '''A suggestion''' (`suggestion`, the app's guess at the next message) shows in the accent colour in the empty
  *    field, in the placeholder's place. Tab or Right takes it (`onAcceptSuggestion` hears it and it is written in,
  *    the caret after it); typing puts it away while there is anything in the field, and it is back once the field is
  *    emptied again; Escape, taking it, or sending what was written puts it away until the next suggestion. Right in the
  *    field never goes on to Stop or Send with a keyboard (Tab does), so one pressed before it shows costs nothing. Where
  *    there is no Tab or Right (a touch screen, a remote) it is a chip above the field instead, taken with a tap or OK.
  *    A screen reader is told a suggestion has come, and how to take it.
  *  - '''Files''': the attach button opens the platform's picker (`Files.pick`) and files dropped on the composer
  *    come too, each a chip to take off again. What `accept` names (the picker's types: "image/\*", ".txt"), `allow`
  *    agrees to and `maxSize` fits is added; anything else is refused with a word saying why. A picture's preview
  *    is let go (`Files.release`) once its file leaves the draft, taken off or sent: an app that shows a sent picture
  *    reads its `bytes`. A platform with no picker (a Roku, an Apple TV, a television) shows no button, and an app
  *    turns files off altogether with `attachable` (a visitor's conversation, words only).
  *  - '''Pasting''' (`pasted`): the app decides what a paste becomes before it lands, words or a file: a paste of a
  *    log or a whole file can go with the message as a chip named after its first line (`ComposerPaste.longAsFile`),
  *    rather than flooding it. What `accept`, `allow` and `maxSize` refuse is refused as a dropped file is.
  *    A picture pasted (a screenshot, an image viewer's copy, a keyboard's sticker) or a file copied in a file
  *    manager goes with the message as a dropped one does, a picture with no name of its own named
  *    "Pasted image 2026-11-30 at 13.05.12.png" (`InputView.pasteName`); the words beside it still paste as words,
  *    and `pastedFiles` decides what each becomes.
  *  - '''Completions''' (`complete`): typing one of `triggers` ('@' for a mention, '/' for a command at the start)
  *    asks the app for completions of what follows it, listed over the composer. Up and Down move through them,
  *    Enter or Tab puts the lit one in place of the word, and Escape closes them. None on a remote.
  *  - '''Out of use''' (`enabled` false: no connection, say): the field keeps its words but takes no typing, and Send,
  *    the attach button and the app's controls are dimmed and do nothing, a screen reader hearing that they are
  *    disabled. The focus still reaches the field, and Enter does nothing.
  *  - '''Narrow''' (under `compactWidth`, a phone): the controls are smaller, and where the app has controls of its
  *    own at the start (`leading`), they and the attach button fold into a "+" that opens them in a row above the
  *    field. `trailing` stays beside Send, so a microphone is always one tap away.
  *  - '''A remote''' (a Roku, an Apple TV): one line, written on the platform's keyboard, with Send beside it.
  *  - '''Words''' (`words`): what it says on its controls and to a screen reader, in the language in use unless the
  *    app gives its own (`ComposerWords`), and following a change of it: they are read where they are said.
  *
  * {{{
  *   val composer = new Composer(draft => chat.send(draft.text, draft.attachments), onStop = () => chat.stop(),
  *     complete = Some((trigger, prefix) => people.find(prefix).map(_.map(p => Completion(p.name, "@" + p.handle)))),
  *     triggers = List(CompletionTrigger('@')), accept = List("image/\*", ".txt"), maxSize = Some(10L * 1024 * 1024))
  *   composer.size.width := ui.size.width() - 32.0
  *   composer.busy := chat.replying()
  *   composer.suggestion := chat.nextGuess()
  *   composer.trailing.children += micButton
  * }}} */
class Composer(onSend: Draft => Unit,
               onStop: () => Unit = () => (),
               onAcceptSuggestion: String => Unit = _ => (),
               complete: Option[(Char, String) => Task[Vector[Completion]]] = None,
               triggers: List[CompletionTrigger] = Nil,
               accept: List[String] = Nil,
               allow: Attachment => Boolean = _ => true,
               maxSize: Option[Long] = None,
               wordsOf: => ComposerWords = ComposerWords(),
               maxHeight: Double = 200.0,
               val touch: Boolean = Composer.touchScreen(),
               width: Double = 640.0) extends Container {
  // the parts shown and taken away again as the composer changes (`aside`): kept while away, and taken apart with it
  // whether they show or not
  private var asides: List[Component] = Nil
  private def aside[C <: Component](c: C): C = {
    asides = Component.heldAside(c) :: asides
    c
  }

  /** What is written, both ways: the app can set it, or clear it. */
  val text: Var[String] = own(Var(""))
  /** The files going with it, both ways. */
  val attachments: Var[List[Attachment]] = own(Var(Nil))
  /** The app's own chips, after the files in their row and drawn as they are (`ComposerChip`): what is set on the
    * draft, such as where it goes, pressed to change and taken off by their ×. They are the draft's, not files: never
    * sent, and kept or cleared by the app as messages go. A chip set again under the same key is changed in place. They
    * are the place "app" of `chips`. */
  val extraChips: Var[List[ComposerChip]] = own(Var(Nil))
  /** The places in the row of chips over the field, in order (`Composer.chips`, the app's, until it is given its own):
    * EveryUI's own are the files' chips ("files") and the app's `extraChips` ("app"); a place of the app's
    * (`StackItem`) shows what it gives for the composer, made once, as one chip more in its place. The row shows while
    * any place shows something; Up from the start of the field goes to it. */
  val chips: Stack[Composer] = Composer.chips.derive(this)
  /** The app's own messages in the queue's strip, before the composer's (`HeldDraft`): ones already sent and waiting
    * elsewhere, shown as queued, never sent by the composer, never moved. What can be done to each is the app's
    * (`draftActions`). The strip shows while there are any, whether or not the composer queues its own
    * (`queueWhileBusy`). None by default. */
  val held: Var[List[HeldDraft]] = own(Var(Nil))
  /** What the "+" menu at the start of the line offers (`Composer.addActions`, the app's, until it is given its own):
    * EveryUI's own ("composer": Upload files where files can go, Mention someone where the app completes mentions,
    * Emoji where `emojiInMenu`, Formatting where `formattingInMenu`), then the app's `plusItems` ("app"), a rule between one provider's and the next's. The
    * "+" shows only where it would offer something. */
  val addActions: Actions[Composer] = Composer.addActions.derive(this)
  /** What a paused queue's line offers after Resume (`Composer.pausedActions`, the app's, until it is given its own):
    * EveryUI's own ("queue": Send next, "queue.sendNext", while the composer can send it, and Clear queue,
    * "queue.clear"), then the app's `queueActions` ("app"). */
  val pausedActions: Actions[Composer] = Composer.pausedActions.derive(this)
  /** What can be done to each message in the queue (`Composer.draftActions`, the app's, until it is given its own),
    * handed it (`QueuedCtx`): the app's `queuedActions` ("app"), as stops of their own on its chip, then EveryUI's own
    * ("queue": Edit, "queue.edit", and Remove, "queue.remove", for the composer's own messages: a press on the chip,
    * Enter and E edit it, Delete removes it). */
  val draftActions: Actions[QueuedCtx] = Composer.draftActions.derive(this)
  /** What is drawn for each message in the queue (`Composer.queueChip`, the app's, until it is given its own): EveryUI's
    * own `QueueChip` (`QueuedCtx.chip`), replaced or decorated (a second line, a badge). */
  val queueChip: Part[QueuedCtx] = Composer.queueChip.derive(this)
  /** What a press on a file's chip does: the app's, where it sets one, for every file it `canOpen`; else a picture is
    * shown whole over the screen (`preview`) and any other file's chip is not pressed at all. */
  val onAttachmentOpen: Var[Option[Attachment => Unit]] = own(Var(None))
  /** Whether a file's chip opens at all: one this says no to is no button (a zip the app has nothing to show of), and
    * one it says yes to opens as `onAttachmentOpen` says. Every file, by default. */
  val canOpen: Var[Attachment => Boolean] = own(Var((_: Attachment) => true))
  /** Whether a reply is coming: Stop shows before Send, Send stays where it is and sends nothing (unless it queues,
    * `queueWhileBusy`), and Enter sends nothing. */
  val busy: Var[Boolean] = own(Var(false))
  /** Whether it is in use at all. */
  val enabled: Var[Boolean] = own(Var(true))
  /** Whether files can go with a message (the default): off, there is no attach button (on the line, or in the tray behind
    * "+"), files dropped on it are not taken, a paste `pasted` would make a file lands as words, and `pick` does nothing.
    * Files already attached stay until sent or taken off; the app clears `attachments` where it wants them gone. */
  val attachable: Var[Boolean] = own(Var(true))
  /** What the empty field says: "Message" in the language in use (Words' "composer.placeholder"), following it, until
    * the app sets its own. */
  val placeholder: Var[String] = own(Var(everyui.i18n.Words("composer.placeholder")))
  /** What it says on its controls and to a screen reader (`ComposerWords`), as the app gave them, read as they are said:
    * by default, and in whatever the app leaves out, the language in use, following a change of it. */
  def words: ComposerWords = wordsOf
  /** The app's guess at the next message, shown in the empty field (or as a chip) until it is taken or put away. */
  val suggestion: Var[Option[String]] = own(Var(None))
  /** The app's own controls before the field (a model to choose), and after it, before Send (a microphone). */
  val leading: Container = aside(Composer.slot())
  val trailing: Container = aside(Composer.slot())
  /** Narrower than this, it is a phone's: smaller controls, and `leading` folded behind "+". */
  val compactWidth: Var[Double] = own(Var(480.0))
  /** What a paste into the field becomes, asked with the words on the clipboard before they land (`ComposerPaste`): they
    * land, other words land in their place, nothing does, or they go with the message as a file, a chip as a dropped
    * file is (`longAsFile` for a log or a stack trace). None, the default, lets every paste land. */
  val pasted: Var[Option[String => ComposerPaste]] = own(Var(None))
  /** What a pasted picture or file becomes before it goes with the message (`InputView.pastedFiles`): a screenshot or
    * a picture copied in an image viewer, named "Pasted image 2026-11-30 at 13.05.12.png" (`field.pasteName`), or a
    * file copied in a file manager, by its own name. None, the default, takes each as it is, a chip as a dropped file
    * is; the app's function can take it, take another in its place (renamed, made smaller), or refuse it (None), and
    * `Some(_ => None)` takes none, a paste of them then doing nothing. Words on the clipboard beside a picture still
    * paste as words, as `pasted` says. What `accept`, `allow` and `maxSize` refuse is refused as a dropped file is, with
    * a word saying why; and where files cannot go (`attachable` off, a remote) none is taken. */
  val pastedFiles: Var[Option[Attachment => Option[Attachment]]] = own(Var(None))
  /** Whether an emoji's name typed between colons (`:tada:`) becomes the emoji as its closing colon is typed, with a
    * list of the emoji whose names start with what follows a colon, after two letters, as completions are listed; and
    * Backspace just after one gives the name back. The app's own (`everyui.emoji.CustomEmoji`) are listed too, by their
    * pictures, and stay as their names, which a message draws as their pictures. On, the default; a remote never offers
    * it. */
  val emojiShortcodes: Var[Boolean] = own(Var(true))
  /** Whether a face typed in letters becomes its emoji (`everyui.emoji.Emoji.faces`: `:)` and `:-)` 🙂, `;)` 😉, `:(`
    * 🙁, `:D` 😃, `:P` and `:p` 😛, `:O` 😮, `:'(` 😢, `<3` ❤️, `</3` 💔, `:|` 😐, `XD` 😆) as a space or a new line is
    * typed after it, or as the message is sent, where it stands alone as a word (at the start, or after a space), and
    * not in code, a link or an address; a Backspace straight after puts back what was typed, and that spot is left as
    * it is from then on. What the app puts in is never changed. On, the default; a remote never does it. */
  val emoticons: Var[Boolean] = own(Var(true))
  /** Whether a button beside Send opens an emoji picker (`everyui.emoji.EmojiPicker`), the one chosen put in at the
    * caret. On, the default; a remote never shows it. */
  val emojiPicker: Var[Boolean] = own(Var(true))
  /** Whether the emoji picker is offered in the "+" menu rather than by a button of its own beside Send. Off, the
    * default. */
  val emojiInMenu: Var[Boolean] = own(Var(false))
  /** The app's entries in the "+" menu at the start of the line, after its own (Upload files where files can go, Mention
    * someone where the app completes mentions, Emoji where `emojiInMenu`, Formatting where `formattingInMenu`): Import a chat, Add a web page, Start a poll.
    * The "+" shows only where the menu would hold something. */
  val plusItems: Var[List[ComposerItem]] = own(Var(Nil))
  /** Whether a message sent while a reply is coming waits in `queue` for its own turn, rather than Enter doing nothing.
    * Off, the default, the composer is as it always was. */
  val queueWhileBusy: Var[Boolean] = own(Var(false))
  /** The messages waiting, the next first: the app may read it, seed it (a reload keeping it) or clear it. */
  val queue: Var[List[Draft]] = own(Var(Nil))
  /** What Stop does to a queue: pauses it (for now the default) or lets it go on. */
  val queueAfterStop: Var[QueueAfterStop] = own(Var(QueueAfterStop.Pause))
  /** Whether the queue is paused, after Stop: it waits until it is resumed (`resume`), or another message is sent. */
  val queuePaused: Var[Boolean] = own(Var(false))
  /** How long `busy` must stay false before the next queued message goes, in seconds: a fall that rises again sooner
    * is a flicker within one reply, not its end. */
  val queueSettle: Var[Double] = own(Var(0.3))
  /** How long after `onSend` the composer waits for `busy` to rise, in seconds, before taking it that the message
    * started no reply at all (a message to a person). */
  val queueStartWait: Var[Double] = own(Var(3.0))
  /** The most room the queue's messages take before they scroll. */
  val queueMaxHeight: Var[Double] = own(Var(136.0))
  /** The app's own actions on a paused queue ("Stop running commands"), on its line after Resume, Send next and Clear
    * queue, in order; those that do not fit beside its words go into a ⋮ menu at its end. */
  val queueActions: Var[List[QueueAction]] = own(Var(Nil))
  /** The app's own actions on each queued message ("Send now", "Stop and send"), as small buttons on its chip before
    * Edit and Remove, in order: none by default. A press runs one, and the message leaves the queue where it answers
    * true. */
  val queuedActions: Var[Draft => List[QueuedAction]] = own(Var((_: Draft) => Nil))
  /** Whether the field shows formatting as formatting (`richField`, a [[everyui.rich.RichTextEditor]]), its toolbar a
    * button away, the message its Markdown as typed (`RichDoc.typed`): what is sent, queued and put back is Markdown,
    * as a box of plain lines sends it. What is written stays as the field changes. Off, the default; a remote never
    * has it. */
  val rich: Var[Boolean] = own(Var(false))
  /** Whether Enter alone sends (the default; Shift+Enter a new line). Off, Enter is a new line and Primary+Enter sends,
    * in a rich field and a plain one alike. Either way, in a rich field's list or block of code Enter goes on with it. */
  val enterSends: Var[Boolean] = own(Var(true))
  /** Whether the rich field's toolbar shows over it (`rich`): its button beside Send turns it over. Off, the default; it
    * floats over words chosen in the field all the same, and on a phone shows while they are chosen. */
  val formatting: Var[Boolean] = own(Var(false))
  /** Whether the rich field's toolbar is turned over in the "+" menu ("Formatting", ticked while `formatting` is on)
    * rather than by a button of its own beside Send, as `emojiInMenu` is for the emoji (0.1.142). Choosing it gives the
    * words the focus back, the caret where it was. It may change as the person writes: the field is left as it is. Off,
    * the default. */
  val formattingInMenu: Var[Boolean] = own(Var(false))

  /** Whether the controls are a phone's. */
  val compact: Val[Boolean] = own(Val(size.width() < compactWidth()))

  private val remote = !Platform.nativeInput() || Platform.remoteNavigation()
  private val pickable = !remote && Files.pickable
  // its sizes (`Theme.typeScale`, `Theme.density`, `Theme.shape`: a field's corners), how faint it is out of use
  // (`Theme.dim`) and its glyphs (`Icons`), read as it is made
  private val points = Theme.typeScale().size(Theme.typeScale().body, 15.0)
  private val smallPoints = Theme.typeScale().size(Theme.typeScale().small, 13.0)
  // its geometry (`Composer.defaults.geometry`: the tokens', unless the app gives its own), read as it is made
  private val geometry: ComposerGeometry = Composer.defaults.geometry()
  private val gap = geometry.gap
  private val tight = geometry.tight
  private val nudge = Theme.density().of(2.0)
  private val lineHeight = geometry.lineHeight
  private val padCompact = geometry.padCompact
  private val padWide = geometry.padWide
  private val fieldPad = geometry.fieldPad
  private val cornerCompact = geometry.cornerCompact
  private val cornerWide = geometry.cornerWide
  private val outOfUse = Theme.dim().of(Theme.dim().disabled, 0.5)
  private val fieldOutOfUse = Theme.dim().of(Theme.dim().disabled, 0.6)
  private val addGlyph = Icons.add()
  private val closeGlyph = Icons.close()
  private val attachGlyph = Icons.attach()
  private val sendGlyph = Icons.send()
  // (the glyph of Remove on each of its queued messages, `Composer.draftActions`)
  private[chat] val removeGlyph = Icons.close()
  // the suggestion's chip: its glyph, where its words start, its room past them, its height and corner (a chip's)
  private val sparkSize = Theme.density().of(16.0)
  private val sparkAt = Theme.density().of(10.0)
  private val chipWordsAt = Theme.density().of(32.0)
  private val chipRoom = Theme.density().of(44.0)
  private val chipTall = Theme.density().of(32.0)
  private val chipCorner = Theme.shape().corner(Theme.shape().chip, 16.0)
  // the least room from the window's edge of its list of completions
  private val margin = Theme.density().of(8.0)
  private val pad: Val[Double] = own(Val(if (compact()) padCompact else padWide))
  /** How round the card's corners are: 18 when compact, else 20 (under the app's `Theme.shape`, a field's). ChatView
    * rounds its status bar to match. */
  val cornerRadius: Val[Double] = own(Val(if (compact()) cornerCompact else cornerWide))

  // the suggestion put away for this turn: by Escape, by taking it, or by sending what was written; typing only hides
  // it while the field has something in it (`suggesting`)
  private val dismissed: Var[Boolean] = own(Var(false))
  private val dropping: Var[Boolean] = own(Var(false))
  private val trayOpen: Var[Boolean] = own(Var(false))

  /** Whether there is something to send: words, or a file. */
  val sendable: Val[Boolean] = own(Val(text().trim.nonEmpty || attachments().nonEmpty))
  /** Whether the suggestion shows now. */
  val suggesting: Val[Boolean] = own(Val(enabled() && text().isEmpty && suggestion().exists(_.nonEmpty) && !dismissed()))

  private val completions: Var[Vector[Completion]] = own(Var(Vector.empty))
  private val lit: Var[Int] = own(Var(0))
  private var word: Option[TriggerWord] = None
  private var asked = 0
  private var popup: Option[CompletionPopup] = None
  // the app's controls made unfocusable while it is out of use, to be given their focus back
  private var parked: List[Component] = Nil
  // the attachments as they were, to see which left
  private var heldFiles: List[Attachment] = Nil
  // the queue's messages as they were, to see which left it
  private var waiting: List[Draft] = Nil
  // while a message moves between the field and the queue (an edit), its files are in neither for a moment
  private var shuffling = false
  // a message the composer sent whose reply has not yet been seen to start and end: the next waits for it
  private val awaiting: Var[Boolean] = own(Var(false))
  private var risen = false
  private var settles = 0
  private var waits = 0
  // the queued message the one being edited stood before, so that queued again it goes back into its place
  private var returning: Option[Draft] = None
  // what the queue said to a screen reader, newest first (for the specs: the desktop's announce says nothing)
  private[chat] var announced: List[String] = Nil
  private var queueMade = false

  /** The box of lines. */
  val field: ComposerField = new ComposerField(_ => ComposerAction.Pass, act, !remote, lineHeight, maxHeight, points) {
    // the composer's keys (`Composer.keys`), as `ComposerKeys` rules
    override def keysFor(e: KeyEvent): Option[() => Unit] = keysOn(e)
    override def keysListed: List[Command] = keys.listed(Composer.this)
  }
  /** This composer's keys (`Composer.keys`), in its field, to rebind, unbind or add to here alone. */
  val keys: everyui.seam.Keys[Composer] = Composer.keys.derive()
  private def keysOn(e: KeyEvent): Option[() => Unit] = keys.find(e, this)
  // (a press given straight to the field: through the focus layer, a command runs where `keysFor` finds it)
  field.event.key.down.attach(e => keysOn(e).foreach(f => f()))
  // what a key a command is bound to by default does now, as `ComposerKeys` rules, where it is one of `intents`
  private[chat] def keyAction(e: KeyEvent, intents: List[ComposerAction]): Option[() => Unit] = {
    val action = ComposerKeys.action(e, state(), Platform.keyComposing())
    if (intents.contains(action)) Some(() => act(action)) else None
  }

  /** The box of plain lines as the composer talks to it (`ComposerInput`): the words are `text`, as they always were. */
  private val plainInput: ComposerInput = new ComposerInput {
    def view: Component = field
    def stop: Component = field
    def value: Var[String] = field.value
    def inFocus: Val[Boolean] = field.focused
    def lines: Val[Double] = field.lines
    def editing: Boolean = field.editing()
    def edit(): Unit = {
      field.focus()
      field.editing @= true
    }
    def atStart: Boolean = field.field.exists(_.caret == 0)
    def inBlock: Boolean = false
    def spot: ComposerSpot = ComposerSpot(text(), field.field.map(_.caret).getOrElse(text().length), first = true)
    def replace(from: Int, to: Int, words: String, caret: Int): Unit = {
      val now = text()
      text @= now.substring(0, math.max(0, math.min(from, now.length))) + words +
        now.substring(math.max(0, math.min(to, now.length)))
      field.field.foreach(f => Platform.later(() => f.moveCaret(caret)))
    }
    def insert(words: String): Unit = {
      val now = text()
      val caret = math.max(0, math.min(now.length, field.field.map(_.caret).getOrElse(now.length)))
      replace(caret, caret, words, caret + words.length)
    }
    def caretToEnd(): Unit = field.field.foreach(f => Platform.later(() => f.moveCaret(text().length)))
    // (a face it ends with made its emoji, as a space after it would have made it)
    def sent(): String = emojiTyping.sent(text())
  }
  // the field written in now: the plain one, or the rich one while `rich` is on
  private val current: Var[ComposerInput] = own(Var(plainInput))
  /** The field written in now (`ComposerInput`): the box of plain lines (`field`), or the rich one (`richField`) while
    * `rich` is on. */
  def input: ComposerInput = current()
  // whether the field is the rich one: asked for, and never on a remote
  private val richOn: Val[Boolean] = own(Val(rich() && !remote))
  // where the words of the field written in stand in it
  private val inset: Val[ComposerInset] = own(Val(current().inset.getOrElse(ComposerInset(fieldPad, fieldPad))))
  // the rich field, once it is first asked for
  private var richMade: Option[ComposerRichField] = None
  // its toolbar over the line, made with it
  private var barMade: Option[FormatBar] = None
  /** The rich field (`rich`), made the first time it is asked for: its editor (`editor`), and what its toolbar does. */
  def richField: ComposerRichField = richMade.getOrElse(makeRich())

  private val card = new Container
  private val ghost = new TextView {
    whiteSpace @= WhiteSpace.Normal
    font.size @= points
    color := Theme.accentText()
  }
  // the "+" at the start of the line, opening the menu of what can go with a message; on a phone, its entry in the tray
  private lazy val plusButton: IconButton = aside(new IconButton(addGlyph, words.add, () => openPlus(plusButton)))
  private val moreButton = aside(new IconButton(addGlyph, words.more, () => trayOpen @= !trayOpen()))
  // beside Send while the field is the rich one, unless `formattingInMenu`: the toolbar shown over the line, or not
  // (`formatting`)
  private lazy val formatButton: ToggleButton = {
    val b = aside(new ToggleButton(formatting, FormatBar.formatting, MaterialIcon.TextFormat))
    b.disabled := !enabled()
    b
  }
  private lazy val emojiButton: IconButton = aside(new IconButton(MaterialIcon.InsertEmoticon,
    everyui.emoji.EmojiWords.emoji, () => everyui.emoji.EmojiPicker.open(emojiButton, emoji => insert(emoji))))
  private lazy val trayPlus: Button = aside {
    val b = new Button(words.add, () => openPlus(trayPlus), ButtonStyle.Text, Some(addGlyph), smallPoints)
    b.label := words.add
    b
  }
  // Stop, before Send while a reply is coming: a button of its own, never in Send's place
  private val stopButton = aside(new StopButton(words.stop))
  private val start = Row(tight, middle = true)()
  private val end = Row(tight, middle = true)()
  private val tray = aside(Row(gap, middle = true)())
  private val chipRow = aside(new Container)
  // what the row of chips holds: a chip for each file, then the app's
  private var fileChips: List[AttachmentChip] = Nil
  private var appChips: List[ComposerChipView] = Nil
  private val chip = aside(new Container)
  private val chipWords = new TextView {
    font.size @= smallPoints
    color := Theme.accentText()
  }
  private val shield = aside(new Container)
  private val veil = aside(new Container)

  /** Whether `leading` is folded behind "+". */
  private val crowded: Val[Boolean] = own(Val(compact() && leading.children().nonEmpty))
  /** Whether the suggestion is a chip rather than words in the field. */
  private val asChip: Boolean = touch || remote

  /** Whether what is sent now goes into the queue: while a reply comes, while one just asked for has not been seen to
    * start and end, and while messages already wait to go (unless the queue is paused). */
  val holding: Val[Boolean] =
    own(Val(queueWhileBusy() && (busy() || awaiting() || (queue().nonEmpty && !queuePaused()))))
  // the queue shows over the field, and Send says it adds to the queue while a reply comes
  private val queueShown: Val[Boolean] = own(Val((queueWhileBusy() && queue().nonEmpty) || held().nonEmpty))
  private val queueing: Val[Boolean] = own(Val(queueWhileBusy() && busy()))
  // Send, always last and in the same place: it sends, or while a reply comes queues ("Add to queue") or is out of use;
  // it is never Stop
  private val sendButton = aside(new SendButton(if (queueing()) ChatWords.addToQueue else words.send, words.stop))
  // Stop and Send, apart by more than a finger's reach of each (their 44 targets do not touch), Send at the end
  private val stopGap = math.max(gap, Theme.density().of(44.0) - Theme.density().of(36.0) + gap)
  private val sendPair = aside(Row(stopGap, middle = true)())
  // whether the next queued message may go: the composer idle, nothing it sent still to start and end, not paused
  private val drainable: Val[Boolean] = own(Val(queueWhileBusy() && enabled() && !busy() && !awaiting() &&
    !queuePaused() && queue().nonEmpty))
  // whether Send next may send the queue's next message now: as a drain would, but paused or not
  private[chat] val nextReady: Val[Boolean] = own(Val(queueWhileBusy() && enabled() && !busy() && !awaiting() &&
    queue().nonEmpty))
  private lazy val queueView: DraftQueue = {
    queueMade = true
    val q = new DraftQueue(this, field)
    q.position.left := pad()
    q.position.top := pad()
    q.size.width := card.size.width() - pad() * 2.0
    aside(q)
  }
  private val queueSpace: Val[Double] = own(Val(if (queueShown()) queueView.size.height() + gap else 0.0))

  private def state(): ComposerState = ComposerState(touch, enabled(), busy(), current().editing, sendable(),
    suggesting() && !asChip, popup.nonEmpty, queueWhileBusy(), queueShown(),
    (queueShown() || chipsShown()) && current().atStart, chipsShown(), enterSends(), current().inBlock)

  size.width @= width

  // --- the field -------------------------------------------------------------------------------------------------
  // emoji made as the message is typed (names and faces), the same as in any field (`EmojiTyping`): only what the
  // person types, never what the app puts in, and never on a remote
  private val emojiTyping = new everyui.text.EmojiTyping(text, field.field, () => !remote && emojiShortcodes(),
    () => !remote && emoticons())
  field.value.attach(v => if (text() != v) emojiTyping.typed(v))
  text.attach { v =>
    if (field.value() != v) field.value @= v
    // (the rich field, while it is the one written in, follows too: Markdown put back read into its document)
    richMade.foreach(r => if (richOn() && r.value() != v) r.value @= v)
    if ((complete.nonEmpty || emojiShortcodes()) && !remote) Platform.later(() => lookup())
  }
  suggestion.attach(_ => dismissed @= false)
  field.hint := (if (suggesting() && !asChip) "" else placeholder())
  field.disabled := !enabled()
  field.pasted @= Some(pastedWords)
  field.pastedFiles := (if (attachable() && !remote) Some(pastedFile) else None)
  field.field.foreach { f =>
    f.disabled := !enabled()
    f.semantics := Semantics(label = if (suggesting() && !asChip)
      placeholder() + ". " + words.suggestion + ": " + suggestion().getOrElse("") + ". " + words.accept + "." else "")
  }
  suggesting.attach(on => if (on) Platform.announce(words.suggestion + ": " + suggestion().getOrElse("") + ". " +
    (if (asChip) "" else words.accept + ".")))
  field.focused.attach(f => if (!f) closeCompletions())
  // the words it shows behind the field, as tall as they need the field to be
  ghost.content := (if (suggesting() && !asChip) suggestion().getOrElse("") else "")
  ghost.visible := suggesting() && !asChip
  // (in the place of the field's own words: a rich field's surface has no room at its sides)
  ghost.font.lineHeight := inset().line
  ghost.size.width := current().view.size.width() - inset().across * 2.0
  ghost.position.left := current().view.position.left() + inset().across
  ghost.position.top := current().view.position.top() + inset().down
  field.size.height := {
    val wanted = math.max(field.lines(), if (suggesting() && !asChip) ghost.size.height() + fieldPad * 2.0 else 0.0)
    if (remote) lineHeight else math.max(lineHeight, math.min(maxHeight, wanted))
  }

  // --- the controls ----------------------------------------------------------------------------------------------
  plusButton.disabled := !enabled()
  emojiButton.disabled := !enabled()
  moreButton.disabled := !enabled()
  trayPlus.enabled := enabled()
  moreButton.icon.icon := (if (trayOpen()) closeGlyph else addGlyph)
  // (a press on Send only ever sends or queues: it reads nothing of `busy` to stop)
  sendButton.usable := enabled() && sendable() && (!busy() || queueWhileBusy())
  sendButton.pressed.attach(_ => send())
  stopButton.usable := enabled()
  stopButton.pressed.attach(_ => stop())
  start.opacity := (if (enabled()) 1.0 else outOfUse)
  end.opacity := (if (enabled()) 1.0 else outOfUse)
  tray.opacity := (if (enabled()) 1.0 else outOfUse)
  field.opacity := (if (enabled()) 1.0 else fieldOutOfUse)

  // --- the suggestion as a chip ----------------------------------------------------------------------------------
  private val spark = new MaterialIconView(MaterialIcon.AutoAwesome, sparkSize)
  spark.color := Theme.accent()
  spark.position.left @= sparkAt
  spark.position.middle := chip.size.middle()
  chipWords.content := suggestion().getOrElse("")
  chipWords.position.left @= chipWordsAt
  chipWords.position.middle := chip.size.middle()
  chipWords.maxWidth := math.max(40.0, size.width() - (chipWordsAt + sparkSize))
  // one line in its pill, cut short with an ellipsis where it does not fit: the whole of it is its tooltip and its name
  chipWords.whiteSpace @= WhiteSpace.NoWrap
  chipWords.textOverflow @= everyui.component.types.TextOverflow.Ellipsis
  chip.tooltip := suggestion().getOrElse("")
  chip.focusable @= true
  chip.size.width := chipWords.size.width() + chipRoom
  chip.size.height @= chipTall
  chip.radius @= chipCorner
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(chip, () => chip.focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  chip.borderWidth := (if (chip.focusShown() && FocusLook.onEdge(chip)) FocusLook.widthOf(2.0) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(chip, () => chip.focusShown())
  chip.borderColor := (if (chip.focusShown() && FocusLook.onEdge(chip)) FocusLook.ringOf(Theme.accent()) else Theme.border())
  chip.backgroundColor := (if (chip.focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (chip.event.pointer.over()) Theme.controlLit() else Theme.raised())
    else if (chip.event.pointer.over()) Theme.controlLit() else Theme.raised())
  chip.semantics := Semantics.button(words.suggestion + ": " + suggestion().getOrElse(""))
  chip.children ++= List(spark, chipWords)
  chip.tapSlop @= true
  chip.event.click.attach { e =>
    e.consume()
    acceptSuggestion()
  }
  private val chipShown: Val[Boolean] = own(Val(asChip && suggesting()))

  // --- the card: the queue, tray, chips, then the line ---------------------------------------------------------------
  chipRow.layout @= Some(FlowLayout(gap, gap))
  chipRow.size.width := card.size.width() - pad() * 2.0
  card.size.width := size.width()
  card.radius := cornerRadius()
  card.backgroundColor := Theme.raised()
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(card,
    () => !dropping() && current().inFocus(), () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  card.borderWidth := (if (dropping()) 2.0
    else if (current().inFocus() && FocusLook.onEdge(card)) FocusLook.widthOf(2.0) else 1.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(card, () => !dropping() && current().inFocus())
  card.borderColor := (if (dropping()) Theme.accent()
    else if (current().inFocus() && FocusLook.onEdge(card)) FocusLook.ringOf(Theme.accent()) else Theme.border())

  private val trayShown: Val[Boolean] = own(Val(crowded() && trayOpen()))
  // how many chips the row holds (`chips`: the files', the app's, and those of the app's places)
  private val chipCount: Var[Int] = own(Var(0))
  /** Whether the row of chips shows: the files, the app's own (`extraChips`), and what the app's places (`chips`)
    * show. */
  val chipsShown: Val[Boolean] = own(Val(chipCount() > 0))
  // the rich field's toolbar over the line: while `formatting` is on, or on a phone while words are chosen in it (where
  // it floats over them elsewhere, `floatingBar`)
  private val barShown: Val[Boolean] = own(Val(current() match {
    case r: ComposerRichField => enabled() && (formatting() || (touch && compact() && !r.editor.selection().collapsed))
    case _ => false
  }))
  private val barSpace: Val[Double] =
    own(Val(if (barShown()) barMade.map(_.size.height() + gap).getOrElse(0.0) else 0.0))
  private val lineTop: Val[Double] = own(Val(pad() + queueSpace() +
    (if (trayShown()) tray.size.height() + gap else 0.0) + (if (chipsShown()) chipRow.size.height() + gap else 0.0) +
    barSpace()))
  // the line's height: the plain field's own (which makes room for a suggestion), or the rich field's, with room for one
  private val line: Val[Double] = own(Val(current() match {
    case r: ComposerRichField =>
      val wanted = if (suggesting() && !asChip) ghost.size.height() + inset().down * 2.0 else 0.0
      math.max(lineHeight, math.max(r.size.height(), math.min(maxHeight, wanted)))
    case _ => math.max(field.size.height(), lineHeight)
  }))

  tray.position.left := pad()
  tray.position.top := pad() + queueSpace()
  chipRow.position.left := pad()
  chipRow.position.top := pad() + queueSpace() + (if (trayShown()) tray.size.height() + gap else 0.0)
  start.position.left := pad()
  start.position.top := lineTop() + line() - (lineHeight + start.size.height()) / 2.0
  end.position.left := card.size.width() - pad() - end.size.width()
  end.position.top := lineTop() + line() - (lineHeight + end.size.height()) / 2.0
  onLine(field)
  card.size.height := lineTop() + line() + pad()
  card.position.top := (if (chipShown()) chip.size.height() + gap else 0.0)
  size.height := card.position.top() + card.size.height()

  // what covers the card: the shield keeps a pointer off what is out of use, the veil says where files are dropped
  shield.size.width := card.size.width()
  shield.size.height := card.size.height()
  // inside the card's edge, which stays lit while files are over it
  veil.position.left @= 2.0
  veil.position.top @= 2.0
  veil.size.width := card.size.width() - 4.0
  veil.size.height := card.size.height() - 4.0
  veil.radius := card.radius() - 2.0
  veil.backgroundColor := Theme.raised()
  private val tint = new Container
  tint.size.width := veil.size.width()
  tint.size.height := veil.size.height()
  tint.radius := veil.radius()
  tint.backgroundColor := Theme.accent().withAlpha(0.14)
  private val veilIcon = new MaterialIconView(MaterialIcon.FileUpload, Theme.density().of(20.0))
  veilIcon.color := Theme.accent()
  private val veilWords = TextView.bound(words.drop, Theme.typeScale().size(Theme.typeScale().body, 14.0),
    Theme.accentText())
  private val veilLine = Row(Theme.density().of(8.0), middle = true)(veilIcon, veilWords)
  veilLine.position.center := veil.size.center()
  veilLine.position.middle := veil.size.middle()
  veil.children ++= List(tint, veilLine)

  card.children ++= List(ghost, field, start, end)
  children += card

  // the field on the line, between the controls at its start and those at its end
  private def onLine(view: Component): Unit = {
    view.position.left := pad() + (if (start.children().isEmpty) tight else start.size.width() + nudge)
    view.position.top := lineTop()
    view.size.width := end.position.left() - view.position.left() - nudge
  }

  // what is in the card follows what shows: a part out of sight is out of the tree, so the focus never lands on it
  chipShown.attach(on => if (on) children += chip else children -= chip)
  chipsShown.attach(on => if (on) card.children += chipRow else card.children -= chipRow)
  trayShown.attach(on => if (on) card.children += tray else card.children -= tray)
  dropping.attach(on => if (on) card.children += veil else card.children -= veil)
  enabled.attach { on =>
    if (on) card.children -= shield else card.children += shield
    inert(leading, !on)
    inert(trailing, !on)
  }
  crowded.attach(_ => arrange())
  trayOpen.attach(_ => arrange())
  attachable.attach(_ => arrange())
  leading.children.attach(_ => arrange())
  trailing.children.attach(_ => arrange())
  emojiPicker.attach(_ => arrange())
  emojiInMenu.attach(_ => arrange())
  formattingInMenu.attach(_ => arrange())
  plusShown.attach(_ => arrange())
  attachments.attach { list =>
    // what left the draft (taken off, sent, or cleared by the app) lets its picture go, unless it waits in the queue
    if (!shuffling) letGo(heldFiles)
    heldFiles = list
    fileChipsMade()
  }
  // made again as what a press does changes
  onAttachmentOpen.attach(_ => fileChipsMade())
  canOpen.attach(_ => fileChipsMade())
  // the app's chips by key, each changed in place, those gone taken apart and those new made
  extraChips.attach { list =>
    val before = appChips
    appChips = list.map(c => before.find(_.chip().key == c.key) match {
      case Some(v) =>
        v.chip @= c
        v
      case None => new ComposerChipView(c, words.remove, enabled())
    })
    rowMade()
    before.filterNot(v => appChips.exists(_ eq v)).foreach(_.dispose())
  }
  // and drawn again as its places change
  chips.items.attach(_ => rowMade())
  // the row reached by Up from the field and left by Down, while it shows
  chipRow.exitFocus(Key.ArrowDown, field)
  chipsShown.attach(on => if (on) field.exitFocus(Key.ArrowUp, chipRow) else field.dropExit(Key.ArrowUp))
  queueShown.attach(on =>
    if (on) chipRow.exitAction(Key.ArrowUp, () => queueView.focusLast()) else chipRow.dropExit(Key.ArrowUp))
  arrange()
  // Stop shows while a reply comes and goes with it; the focus on it as it goes is given to Send first, never to nothing
  busy.attach { on =>
    if (!on && stopButton.focused()) sendButton.focus()
    arrange()
  }

  // --- the queue -------------------------------------------------------------------------------------------------
  queueShown.attach { on =>
    // first in the card, so the focus reaches its messages before the field
    if (on) card.children @= queueView +: card.children()
    else if (queueMade) card.children -= queueView
  }
  queue.attach { q =>
    // a message that left the queue (sent, taken off, or cleared by the app) lets its files' pictures go
    if (!shuffling) letGo(waiting.flatMap(_.attachments))
    val before = waiting.length
    waiting = q
    if (q.isEmpty) queuePaused @= false
    if (queueWhileBusy() && q.length != before) say(if (queuePaused()) ChatWords.queuePaused + ", " +
      ChatWords.queued(q.length) else ChatWords.queued(q.length))
  }
  queuePaused.attach(on =>
    if (on && queueWhileBusy()) say(ChatWords.queuePaused + ", " + ChatWords.queued(queue().length)))
  // the reply to what it sent seen to start, and then to end; a rise also stops a next message about to go
  busy.attach { on =>
    if (on) {
      risen = true
      settles += 1
    }
    else if (awaiting() && risen) awaiting @= false
  }
  drainable.attach(on => if (on) settle())
  // the person clearing the field after an edit: what they write next is a message of its own, for the queue's end
  sendable.attach(on => if (!on) returning = None)

  // --- the rich field --------------------------------------------------------------------------------------------
  richOn.attach(on => switchTo(if (on) richField else plainInput))
  formatting.attach(_ => floatSoon())
  enabled.attach(_ => floatSoon())

  // the rich field made: as the plain one is drawn, placed and wired, its editor's keys the composer's first, and its
  // toolbar made with it
  private def makeRich(): ComposerRichField = {
    val r = aside(new ComposerRichField(lineHeight, maxHeight, points))
    richMade = Some(r)
    r.hint := (if (suggesting() && !asChip) "" else placeholder())
    r.disabled := !enabled()
    r.opacity := (if (enabled()) 1.0 else fieldOutOfUse)
    onLine(r)
    val e = r.editor
    e.firstKeys @= Some((k: KeyEvent) => keysOn(k))
    // the composer lists emoji by name among its completions, as it does for the plain field
    e.listsEmoji @= false
    e.emojiShortcodes := emojiShortcodes()
    e.emoticons := emoticons()
    e.pastedText @= Some(pastedWords)
    e.pastedFiles := (if (attachable()) Some(pastedFile) else None)
    r.value @= text()
    r.value.attach(v => if (richOn() && text() != v) text @= v)
    r.inFocus.attach { f =>
      if (!f) closeCompletions()
      floatSoon()
    }
    e.selection.attach { _ =>
      floatSoon()
      // the caret moved without the words changing (a click, the arrows): completions for the word it is in now
      if ((complete.nonEmpty || emojiShortcodes()) && popup.nonEmpty) Platform.later(() => lookup())
    }
    val b = aside(new FormatBar(e, () => r.askLink()))
    barMade = Some(b)
    b.position.left := pad()
    b.position.top := lineTop() - b.size.height() - gap
    b.maxWidth := card.size.width() - pad() * 2.0
    barShown.attach(on => if (on) card.children += b else card.children -= b)
    r
  }

  // the field written in changed: the other in its place in the card, with what is written and the focus
  private def switchTo(next: ComposerInput): Unit = if (!(current() eq next)) {
    val was = current()
    val focused = was.inFocus()
    closeCompletions()
    next.value @= text()
    card.children @= card.children().map(c => if (c eq was.view) next.view else c)
    current @= next
    chipRow.exitFocus(Key.ArrowDown, next.stop)
    chip.exitFocus(Key.ArrowDown, next.stop)
    plusButton.exitFocus(Key.ArrowRight, next.stop)
    moreButton.exitFocus(Key.ArrowRight, next.stop)
    arrange()
    floatSoon()
    if (focused) {
      next.view.focus()
      next.caretToEnd()
    }
  }

  // the rich field's toolbar floating over the words chosen in it, near them and within the window, where it is not
  // over the line already (`formatting`, a phone's): shown at once, and put away a moment after what is chosen or the
  // focus leaves, so a press on one of its buttons (which takes the focus off the editor until it gives it back) lands
  private var floating: Option[FormatBar] = None
  private var floats = 0
  private def floatWanted: Boolean = current() match {
    case r: ComposerRichField => enabled() && !barShown() && popup.isEmpty && r.inFocus() &&
      !r.editor.selection().collapsed
    case _ => false
  }
  private def floatSoon(): Unit = {
    floats += 1
    val mine = floats
    if (floatWanted) Platform.later(() => if (mine == floats && floatWanted) floatOver())
    else if (floating.nonEmpty) Platform.after(0.25, () => if (mine == floats && !floatWanted) floatAway())
  }
  private def floatOver(): Unit = if (floating.isEmpty) richMade.foreach { r =>
    val root = card.window.root
    val b = new FormatBar(r.editor, () => r.askLink())
    b.maxWidth := root.size.width() - margin * 2.0
    // over the field's first line, or under the card where there is no room over it
    b.position.left := math.max(margin, math.min(card.absoluteLeft + r.position.left(),
      root.size.width() - b.size.width() - margin))
    b.position.top := {
      val over = card.absoluteTop + r.position.top() - b.size.height() - gap
      if (over >= margin) over else card.absoluteTop + card.size.height() + gap
    }
    root.children += b
    floating = Some(b)
  }
  private def floatAway(): Unit = {
    floating.foreach { b =>
      b.window.root.children -= b
      b.dispose()
    }
    floating = None
  }

  /** The rich field's toolbar as it floats over the words chosen in it, while it does. */
  def floatingBar: Option[FormatBar] = floating

  // --- files dropped on it ---------------------------------------------------------------------------------------
  if (!remote) Files.dropTarget(this)(over => dropping @= over && enabled() && attachable())(files =>
    if (enabled() && attachable()) add(files))

  // --- where the arrows go, for a remote and for the parts that are not the field --------------------------------------
  // (the field, Stop and Send: `arrange` sets them as Stop shows or goes)
  chip.exitFocus(Key.ArrowDown, field)
  plusButton.exitFocus(Key.ArrowRight, field)
  moreButton.exitFocus(Key.ArrowRight, field)

  /** The field given the focus: where the person writes next (the rich one while `rich` is on). */
  def focusField(): Unit = current().view.focus()

  /** The draft sent, if there is one to send and the composer may: `onSend` hears it, and the field is empty. Where
    * messages are queued (`queueWhileBusy`) and the composer is `holding`, it goes into the queue instead: at its end,
    * or, for a message taken back out of it to edit, into the place it left. */
  def send(): Unit = if (enabled() && sendable() && (!busy() || queueWhileBusy())) {
    // (a face it ends with made its emoji, as a space after it would have made it)
    val draft = Draft(current().sent(), attachments())
    val queued = holding()
    val back = returning
    returning = None
    closeCompletions()
    // into the queue before the field empties, so its files' pictures are kept for it
    if (queued) enqueue(draft, back)
    if (draft.text.nonEmpty) dismissed @= true
    text @= ""
    attachments @= Nil
    trayOpen @= false
    // back to the field from the Send button, to write the next
    focusField()
    if (!queued) {
      if (queueWhileBusy()) {
        begin()
        // a message sent while the queue is paused goes first, and the queue goes on after it
        queuePaused @= false
      }
      onSend(draft)
    }
  }

  /** The reply asked to stop, while one is coming. A queue is then paused (`queueAfterStop`), or goes on. */
  def stop(): Unit = if (busy()) {
    if (queueWhileBusy() && queue().nonEmpty && queueAfterStop() == QueueAfterStop.Pause) queuePaused @= true
    onStop()
  }

  /** A paused queue sent on again: its next message goes once the composer is idle. */
  def resume(): Unit = queuePaused @= false

  /** The queue's next message sent now, as it would go once the composer is idle, the rest of the queue left as it was
    * (paused, it stays paused): only while nothing the composer sent is still to start and end, so never two at once. */
  def sendNext(): Unit = if (nextReady()) drain()

  /** Every queued message taken off, never to be sent. */
  def clearQueue(): Unit = if (enabled()) queue @= Nil

  /** A queued message taken back out of the queue into the field, to edit: what the field held, if anything, takes
    * its place in the queue rather than being lost, and sent again while the composer is holding, it goes back where
    * it was. */
  def edit(draft: Draft): Unit = if (enabled()) {
    val q = queue()
    val at = q.indexWhere(_ eq draft)
    if (at >= 0) {
      val writing = if (sendable()) Some(Draft(text(), attachments())) else None
      val rest = q.filterNot(_ eq draft)
      closeCompletions()
      shuffling = true
      try {
        queue @= (writing match {
          case Some(c) => rest.take(at) ++ (c :: rest.drop(at))
          case None => rest
        })
        text @= draft.text
        attachments @= draft.attachments
      }
      finally shuffling = false
      returning = writing.orElse(if (at < rest.length) Some(rest(at)) else None)
      if (touch) focusField() else current().edit()
      current().caretToEnd()
    }
  }

  /** A queued message taken off the queue, never to be sent. */
  def unqueue(draft: Draft): Unit = if (enabled()) queue @= queue().filterNot(_ eq draft)

  // `draft` into the queue: before `before` where that still waits, else at the end
  private def enqueue(draft: Draft, before: Option[Draft]): Unit = {
    val q = queue()
    val at = before.map(b => q.indexWhere(_ eq b)).getOrElse(-1)
    queue @= (if (at < 0) q :+ draft else q.take(at) ++ (draft :: q.drop(at)))
  }

  // a message sent: the next waits until `busy` is seen to rise and fall, or, if it never rises, `queueStartWait`
  private def begin(): Unit = {
    risen = false
    awaiting @= true
    waits += 1
    val mine = waits
    Platform.after(queueStartWait(), () => if (mine == waits && awaiting() && !risen) awaiting @= false)
  }

  // the next queued message sent once the composer has stayed idle for `queueSettle`
  private def settle(): Unit = {
    settles += 1
    val mine = settles
    Platform.after(queueSettle(), () => if (mine == settles && drainable()) drain())
  }

  // the queue's next message sent, starting its own reply: one each time the composer is idle
  private def drain(): Unit = queue().headOption.foreach { next =>
    begin()
    queue @= queue().tail
    onSend(next)
  }

  // the files of `before` in neither the field nor the queue now let their pictures go
  private def letGo(before: List[Attachment]): Unit = {
    val queued = queue()
    before.filterNot(a => attachments().exists(_ eq a) || queued.exists(_.attachments.exists(_ eq a)))
      .foreach(a => a.preview.foreach(p => Files.release(p)))
  }

  // a change to the queue said to a screen reader
  private def say(said: String): Unit = {
    announced = said :: announced
    Platform.announce(said)
  }

  /** `words` put in the message at the caret (in place of what is chosen in it), the caret after them, the field
    * focused: an emoji the picker chose, or anything an app puts in. */
  def insert(words: String): Unit = if (enabled()) {
    current().insert(words)
    focusField()
  }

  /** The suggestion written into the field, the caret after it. */
  def acceptSuggestion(): Unit = if (suggesting()) suggestion().foreach { s =>
    dismissed @= true
    text @= s
    focusField()
    // a tap on the chip brings the keyboard up to go on writing
    if (touch) current().edit()
    current().caretToEnd()
    onAcceptSuggestion(s)
  }

  /** The suggestion put away until the next one. */
  def dismissSuggestion(): Unit = dismissed @= true

  /** What the "+" menu holds (`addActions`): Upload files where files can go (`attachable`, and a picker), Mention
    * someone where the app completes mentions (an "@" trigger), Emoji where it is offered there (`emojiInMenu`),
    * Formatting where that is (`formattingInMenu`), then the app's (`plusItems`), a rule between one provider's and the next's. */
  def plusEntries: List[MenuItem] = Composer.entries(addActions.providers().map(_.actions(this)))

  /** EveryUI's own entries in the "+" menu (`addActions`' "composer"): Upload files where files can go (`attachable`, and
    * a picker), Mention someone where the app completes mentions (an "@" trigger), Emoji where it is offered there
    * (`emojiInMenu`), Formatting where that is (`formattingInMenu`, the field a rich one). */
  def ownAdds: List[Action] =
    (if (pickable && attachable()) List(Action.worded("upload", words.upload, attachGlyph)(() => pick()))
      else Nil) ++
      (if (mentions) List(Action.worded("mention", words.mention, MaterialIcon.AlternateEmail)(() => mention())) else Nil) ++
      (if (emojiPicker() && emojiInMenu()) List(Action.worded("emoji", everyui.emoji.EmojiWords.emoji,
        MaterialIcon.InsertEmoticon)(() => everyui.emoji.EmojiPicker.open(plusAnchor, emoji => insert(emoji)))) else Nil) ++
      (if (richOn() && formattingInMenu()) List(Action.worded("formatting", FormatBar.formatting,
        MaterialIcon.TextFormat)(() => turnFormatting()).copy(checked = Some(formatting()))) else Nil)
  // the toolbar shown or put away from the menu, and back to the words: on a phone, with its keyboard
  private def turnFormatting(): Unit = {
    formatting @= !formatting()
    if (touch) current().edit() else focusField()
  }
  // whether the "+" has anything to offer, as what it offers changes
  private lazy val plusShown: Val[Boolean] = own(Val {
    attachable()
    plusItems()
    addActions.providers()
    emojiInMenu()
    emojiPicker()
    formattingInMenu()
    richOn()
    !remote && plusEntries.nonEmpty
  })
  // whether the app completes mentions: an "@" among its triggers
  private def mentions: Boolean = complete.nonEmpty && triggers.exists(_.char == '@')
  // where the "+" opened from, for what it opens in turn
  private var plusAnchor: Component = this

  /** The "+" menu opened from `anchor`: over it where there is no room under it, as at the foot of a page. */
  private def openPlus(anchor: Component): Unit = if (enabled()) {
    plusAnchor = anchor
    everyui.menu.Menu.below(anchor, plusEntries)
  }

  /** An "@" put in at the caret, a space before it where it would touch a word, and the mentions listed. */
  def mention(): Unit = {
    val at = current().spot
    val caret = math.max(0, math.min(at.words.length, at.caret))
    insert(if (caret > 0 && !at.words.charAt(caret - 1).isWhitespace) " @" else "@")
  }

  /** The platform's picker, for files to go with the message. */
  def pick(): Unit = if (enabled() && pickable && attachable()) {
    trayOpen @= false
    Files.pick(accept, multiple = true).map(files => add(files)).startUnit()
  }

  /** Files the person chose or dropped, each added where `accept`, `allow` and `maxSize` agree, and refused with a word
    * where they do not. */
  def add(files: List[PickedFile]): Unit = files.foreach(f => attach(Attachment.of(f)))

  // words pasted into the field, made what the app's `pasted` says before they land: as they are, others, nothing, or
  // a file going with the message
  private def pastedWords(words: String): PasteAction = pasted() match {
    case Some(f) => f(words) match {
      case ComposerPaste.AsText(action) => action
      case ComposerPaste.Attach(a) =>
        if (!attachable()) PasteAction.Insert
        else {
          if (enabled()) attach(a)
          PasteAction.Ignore
        }
    }
    case None => PasteAction.Insert
  }

  // a picture or file pasted into the field, made what the app's `pastedFiles` says, and added as a dropped one is
  private def pastedFile(file: PickedFile): Unit = if (enabled() && attachable()) {
    val a = Attachment.of(file)
    pastedFiles() match {
      case Some(f) => f(a).foreach(attach)
      case None => attach(a)
    }
  }

  /** One attachment added, where it is taken: whether it was. */
  def attach(a: Attachment): Boolean = {
    val fits = maxSize.forall(m => a.size <= m)
    val taken = everyui.file.FileTypes.accepts(accept, a.name, a.mime) && allow(a)
    if (!fits) Toast.show(a.name + " " + words.tooLarge, top = true)
    else if (!taken) Toast.show(a.name + " " + words.notAccepted, top = true)
    if (fits && taken) attachments @= attachments() :+ a
    fits && taken
  }

  /** A picture going with the message shown whole over the screen, in the viewer an author's picture in the transcript
    * opens (`ImageViewer`: zoomed and moved about, Escape, Back or a click outside it closing it, the focus back where
    * it was), without its download button. Nothing for a file that is not a picture, or has nothing to show. */
  def preview(a: Attachment): Unit =
    a.preview.filter(_ => a.image).foreach(source => new everyui.kit.ImageViewer(List(source), 0, saves = false).open())

  // what a press on `a`'s chip does, if anything (`canOpen`, `onAttachmentOpen`)
  private def opener(a: Attachment): Option[() => Unit] = if (!canOpen()(a)) None else onAttachmentOpen() match {
    case Some(open) => Some(() => open(a))
    case None if a.image && a.preview.nonEmpty => Some(() => preview(a))
    case None => None
  }

  // a chip for each file, made again, then the app's
  private def fileChipsMade(): Unit = {
    val was = fileChips
    fileChips = attachments().map(a =>
      new AttachmentChip(a, words.remove, () => remove(a), previewLabel = words.preview, open = opener(a)))
    rowMade()
    was.foreach(_.dispose())
  }

  // what each of the app's places in the row shows, made once for the place
  private var placed: List[(StackItem[Composer], Option[Component])] = Nil

  // the row of chips as its places say, in order: the files', the app's (`extraChips`) and the app's places' own
  private def rowMade(): Unit = {
    val items = chips.items()
    val gone = placed.filterNot(p => items.exists(_ eq p._1))
    placed = items.filterNot(i => (i eq Composer.filesItem) || (i eq Composer.appItem)).map { i =>
      placed.find(_._1 eq i).getOrElse(i -> i.view(this))
    }
    val all: Vector[Component] = items.toVector.flatMap { i =>
      if (i eq Composer.filesItem) fileChips.toVector
      else if (i eq Composer.appItem) appChips.toVector
      else placed.find(_._1 eq i).flatMap(_._2).toVector
    }
    chipRow.children @= all
    gone.foreach(_._2.foreach(_.dispose()))
    if (chipCount() != all.length) chipCount @= all.length
  }

  /** One attachment taken off the message. */
  def remove(a: Attachment): Unit = if (enabled()) {
    attachments @= attachments().filterNot(_ eq a)
    focusField()
  }

  /** The send and stop commands on `keymap`, by `sendChord` and `stopChord` (Primary+Enter and Primary+., which is Cmd+.
    * on a Mac), each in force while it can do something. */
  def commands(keymap: Keymap, id: String = "composer", sendChord: Chord = Composer.sendChord,
               stopChord: Chord = Composer.stopChord): Unit = {
    // made whole rather than by `add(...)(run)`, whose chords and by-name action a Roku cannot tell apart
    val sending = keymap.add(new Command(id + ".send", words.send, List(sendChord), () => send()))
    sending.enabled := enabled() && (!busy() || queueWhileBusy()) && sendable()
    val stopping = keymap.add(new Command(id + ".stop", words.stop, List(stopChord), () => stop()))
    stopping.enabled := busy()
  }

  // what a key the field was asked about does
  private[chat] def act(action: ComposerAction): Unit = action match {
    case ComposerAction.Send => send()
    case ComposerAction.GoOn => current().goOn()
    case ComposerAction.Accept => acceptSuggestion()
    case ComposerAction.Dismiss => dismissSuggestion()
    case ComposerAction.Next =>
      if (completions().nonEmpty) lit @= everyui.text.CompletionKey.step(lit(), completions().length, forward = true)
    case ComposerAction.Previous =>
      if (completions().nonEmpty) lit @= everyui.text.CompletionKey.step(lit(), completions().length, forward = false)
    case ComposerAction.Complete => choose(lit())
    case ComposerAction.Close => closeCompletions()
    case ComposerAction.ToQueue => if (queueShown()) queueView.focusLast()
    case ComposerAction.ToChips => if (chipsShown()) Focus.candidates(chipRow).headOption.foreach(_.focus())
    case _ => ()
  }

  // the controls on the line and in the tray, by how much room there is
  private def arrange(): Unit = {
    start.children.clear()
    end.children.clear()
    tray.children.clear()
    if (crowded()) {
      start.children += moreButton
      if (trayOpen()) {
        if (plusShown()) tray.children += trayPlus
        tray.children += leading
      }
    }
    else {
      if (plusShown()) start.children += plusButton
      if (leading.children().nonEmpty) start.children += leading
    }
    if (richOn() && !formattingInMenu()) end.children += formatButton
    if (emojiPicker() && !emojiInMenu() && !remote) end.children += emojiButton
    if (trailing.children().nonEmpty) end.children += trailing
    // Stop and Send last, Send at the very end: the row grows to the left as Stop shows, so Send stays where it is
    sendPair.children.clear()
    if (busy()) sendPair.children += stopButton
    sendPair.children += sendButton
    end.children += sendPair
    // the arrows from the field to Stop to Send, and back; to Send alone while there is no Stop (right to left, the
    // other way, as they are drawn). With a keyboard, none leaves the field for them: Right there takes a suggestion,
    // and one pressed a moment before it came moved nothing; Tab goes on to them. A remote has only its arrows
    val ahead: Key = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
    val back: Key = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
    val written = current().stop
    val first = if (busy()) stopButton else sendButton
    written match {
      case box: Container => if (remote) box.exitFocus(ahead, first) else box.stopFocus(ahead)
      case _ => ()
    }
    stopButton.dropExit(back)
    stopButton.dropExit(ahead)
    sendButton.dropExit(ahead)
    if (busy()) {
      stopButton.exitFocus(back, written)
      stopButton.exitFocus(ahead, sendButton)
      sendButton.exitFocus(back, stopButton)
    }
    else sendButton.exitFocus(back, written)
  }

  // the focusable parts under `slot` out of the focus's way while the composer is out of use, and back after
  private def inert(slot: Container, off: Boolean): Unit = {
    var pending: List[Component] = List(slot)
    while (pending.nonEmpty) {
      val c = pending.head
      pending = c.childComponents.toList ::: pending.tail
      if (off && c.focusable()) {
        c.focusable @= false
        c.disabled @= true
        parked = c :: parked
      }
      else if (!off && parked.exists(_ eq c)) {
        c.focusable @= true
        c.disabled @= false
        parked = parked.filterNot(_ eq c)
      }
    }
  }

  // the completions for the word at the caret: the emoji whose names start with what follows a colon (two letters on),
  // else the app's; an answer for a word since changed is dropped. In the words the caret is in (`ComposerInput.spot`):
  // the message, or a rich field's block, where a command's trigger counts only in the first
  private def lookup(): Unit = {
    val at = current().spot
    val caret = at.caret
    val named = if (!emojiShortcodes()) None else everyui.text.EmojiTyping.nameAt(at.words, caret)
    val typing = current().inFocus()
    named match {
      case Some(w) if enabled() && typing =>
        asked += 1
        word = Some(w)
        // one of the app's own as its picture and its name, which is what goes in
        showCompletions(everyui.text.EmojiTyping.completions(w.prefix))
      case _ => complete match {
        case Some(f) =>
          asked += 1
          val mine = asked
          TriggerWord.at(at.words, caret, if (at.first) triggers else triggers.filterNot(_.atStart)) match {
            case Some(w) if enabled() && typing =>
              word = Some(w)
              f(w.trigger, w.prefix).map(found => if (mine == asked) showCompletions(found)).startUnit()
            case _ => closeCompletions()
          }
        case None => closeCompletions()
      }
    }
  }

  private def showCompletions(found: Vector[Completion]): Unit = {
    drop()
    completions @= found.take(8)
    lit @= 0
    if (completions().nonEmpty) {
      val p = new CompletionPopup(completions(), lit, math.min(360.0, card.size.width() - pad() * 2.0))
      p.position.left := math.max(margin, card.absoluteLeft + pad())
      p.position.top := math.max(margin, card.absoluteTop - p.size.height() - gap)
      p.chosen.attach(i => choose(i))
      popup = Some(p)
      card.window.root.children += p
    }
  }

  private def closeCompletions(): Unit = {
    asked += 1
    drop()
    word = None
    completions @= Vector.empty
  }

  private def drop(): Unit = {
    popup.foreach { p =>
      p.window.root.children -= p
      p.dispose()
    }
    popup = None
  }

  // the completion at `i` in place of the word being typed
  private def choose(i: Int): Unit = {
    val chosen = if (i >= 0 && i < completions().length) Some(completions()(i)) else None
    val at = word
    closeCompletions()
    chosen.foreach { c =>
      at.foreach { w =>
        // the word's place in the words the caret is in, the completion and a space after it put there
        val words = current().spot.words
        val made = TriggerWord.replace(words, w, c.insert)
        val put = made._1.substring(w.start, made._1.length - (words.length - w.end))
        current().replace(w.start, w.end, put, made._2)
        // (a click on the list took the platform's field out of typing)
        current().edit()
      }
    }
  }

  override def dispose(): Unit = {
    closeCompletions()
    floats += 1
    floatAway()
    super.dispose()
    asides.foreach(_.dispose())
    // (chips whose place was taken out of the row, out of it)
    (fileChips ++ appChips ++ placed.flatMap(_._2.toList)).foreach(c =>
      if (!c.takenApart && c.parent().isEmpty) c.dispose())
  }

  /** EveryUI's own actions on a paused queue's line (`pausedActions`' "queue"): Send next ("queue.sendNext": the next
    * message only, while the composer can send it, the queue still paused) and Clear queue ("queue.clear"). */
  def ownPaused: List[Action] = List(
    Action.worded("queue.sendNext", ChatWords.sendNext, sendGlyph)(() => sendNext()),
    Action.worded("queue.clear", ChatWords.clearQueue, MaterialIcon.ClearAll)(() => clearQueue()))

  override def kind: String = "Composer"
}

object Composer {
  object defaults {
    /** How every composer is laid out (`ComposerGeometry`), read as each is made: EveryUI's own under the app's tokens,
      * followed as they change, until the app gives its own. */
    val geometry: everyui.seam.Policy[ComposerGeometry] = new everyui.seam.Policy(ComposerGeometry.fromTokens)
  }

  // a command doing what its first chord does by default (`ComposerKeys`), where that is one of `intents`
  private def command(id: String, word: String, intents: List[ComposerAction], chords: String*): KeyCommand[Composer] = {
    val first = Chord.parse(chords.head)
    val as = KeyEvent(everyui.event.Keys.of(first.key), first.key, ctrl = first.ctrl, meta = first.meta,
      alt = first.alt, shift = first.shift)
    new KeyCommand[Composer](id, () => everyui.i18n.Words(word), chords.toList.map(Chord.parse), c => {
      // (the primary modifier, as the platform has it, as the key comes)
      val e = if (first.primary) as.copy(ctrl = !Platform.commandKey(), meta = Platform.commandKey()) else as
      c.keyAction(e, intents)
    })
  }

  /** Every composer's keys (`everyui.seam.Keys`), in its field, as `ComposerKeys` rules them: while a list of
    * completions shows, Down and Up move through it ("composer.next", "composer.previous"), Enter or Tab take the lit one
    * ("composer.complete") and Escape closes it ("composer.close"); while a suggestion shows, Tab or Right take it
    * ("composer.accept") and Escape puts it away ("composer.dismiss"); Up at the field's very start goes to the chips
    * ("composer.toChips") or the queue ("composer.toQueue"); Enter sends where the keyboard is not on the screen
    * ("composer.send"), and the primary modifier with Enter everywhere ("composer.sendPrimary"), kept and doing
    * nothing while a reply comes; Shift+Enter in a list, a quote or a block of code, where Enter sends, goes on with it
    * ("composer.goOn"). */
  val keys: everyui.seam.Keys[Composer] = everyui.seam.Keys[Composer](
    command("composer.next", "keys.down", List(ComposerAction.Next), "ArrowDown"),
    command("composer.previous", "keys.up", List(ComposerAction.Previous), "ArrowUp"),
    command("composer.complete", "keys.choose", List(ComposerAction.Complete), "Enter", "Tab"),
    command("composer.close", "keys.close", List(ComposerAction.Close), "Escape"),
    command("composer.accept", "acceptSuggestion", List(ComposerAction.Accept), "Tab", "ArrowRight"),
    command("composer.dismiss", "keys.close", List(ComposerAction.Dismiss), "Escape"),
    command("composer.toChips", "keys.up", List(ComposerAction.ToChips), "ArrowUp"),
    command("composer.toQueue", "keys.up", List(ComposerAction.ToQueue), "ArrowUp"),
    command("composer.send", "keys.send", List(ComposerAction.Send, ComposerAction.Hold), "Enter"),
    command("composer.sendPrimary", "keys.send", List(ComposerAction.Send, ComposerAction.Hold), "Primary+Enter"),
    command("composer.goOn", "keys.goOn", List(ComposerAction.GoOn), "Shift+Enter"))

  /** EveryUI's own places in a composer's row of chips (`chips`), drawn by the composer itself (their `view` gives
    * nothing): the files' chips and the app's `extraChips`. */
  val filesItem: StackItem[Composer] = StackItem("files", (_: Composer) => None)
  val appItem: StackItem[Composer] = StackItem("app", (_: Composer) => None)

  /** The places in every composer's row of chips, in order (a composer's own, `chips`, follows it): the files' chips
    * ("files"), then the app's `extraChips` ("app"). An app's place shows what it gives for the composer as one chip
    * more.
    * {{{
    *   Composer.chips.add(StackItem("model", c => Some(new ModelChip(c))), before = "files")
    * }}} */
  val chips: Stack[Composer] = new Stack(List(filesItem, appItem))

  /** What every composer's "+" menu offers (a composer's own, `addActions`, follows it): EveryUI's own ("composer",
    * `Composer.ownAdds`), then the app's `plusItems` ("app"), a rule between one provider's and the next's. */
  val addActions: Actions[Composer] = new Actions(List(
    ActionProvider("composer", (c: Composer) => c.ownAdds),
    ActionProvider("app", (c: Composer) => c.plusItems().map(_.toAction))))

  /** What every composer's paused queue's line offers after Resume (a composer's own, `pausedActions`, follows it):
    * EveryUI's own ("queue", `Composer.ownPaused`), then the app's `queueActions` ("app"). Those that do not fit
    * beside the line's words go into its ⋮ menu, in order. */
  val pausedActions: Actions[Composer] = new Actions(List(
    ActionProvider("queue", (c: Composer) => c.ownPaused),
    ActionProvider("app", (c: Composer) => c.queueActions().map(_.toAction))), Placement.Inline)

  /** What can be done to each message in every composer's queue (a composer's own, `draftActions`, follows it): the
    * app's `queuedActions` ("app"), then EveryUI's own Edit ("queue.edit") and Remove ("queue.remove") for the
    * composer's own messages ("queue"). An app's message (`HeldDraft`) has only what the app gives it.
    * {{{
    *   Composer.draftActions.add(ActionProvider("held", q => q.held.toList.flatMap(h => List(
    *     Action("queue.edit", "Edit", done => server.withdraw(h.id).foreach(ok => done(ok)), MaterialIcon.Edit),
    *     Action("queue.remove", "Cancel", done => server.cancel(h.id).foreach(ok => done(ok)), MaterialIcon.Close)))))
    * }}} */
  val draftActions: Actions[QueuedCtx] = new Actions(List(
    ActionProvider("app", (q: QueuedCtx) => q.composer.queuedActions()(q.draft).map(_.toAction(() => q.take()))),
    ActionProvider("queue", (q: QueuedCtx) => if (q.held.nonEmpty) Nil else List(
      Action.worded("queue.edit", ChatWords.edit, MaterialIcon.Edit)(() => q.composer.edit(q.draft)),
      Action.worded("queue.remove", ChatWords.remove, q.composer.removeGlyph)(() => q.take())))), Placement.Inline)

  /** What is drawn for each message in every composer's queue (a composer's own, `queueChip`, follows it): EveryUI's own
    * `QueueChip` (`QueuedCtx.chip`), its handle, keys and actions with it; replaced, the app's drawing is a message's
    * whole place in the strip (a stop of its own for the focus where it has one), and decorated, EveryUI's chip keeps
    * all it does.
    * {{{
    *   Composer.queueChip.decorate("line") { (q, chip) => Column(2.0)(chip, TextView.bound(lineOf(q.draft)(), 11.5)) }
    * }}} */
  val queueChip: Part[QueuedCtx] = new Part((q: QueuedCtx) => q.chip)

  /** `groups` of actions as a menu's entries, a rule between one group and the next (`ComposerItem.separator`'s action
    * a rule of its own). Every one is an entry, whatever its placement: the "+" has no other place to offer one
    * (`Placement`). */
  def entries(groups: List[List[Action]]): List[MenuItem] = {
    var out: List[MenuItem] = Nil
    groups.foreach { g =>
      val items = g
        .map(a => if (a.id == ComposerItem.rule) MenuItem.separator else a.toMenuItem)
      if (items.nonEmpty) out = if (out.isEmpty) items else (out :+ MenuItem.separator) ++ items
    }
    out
  }
  /** Send, from anywhere its keymap is in force: Primary+Enter. */
  val sendChord: Chord = Chord("Enter", primary = true)
  /** Stop, while a reply is coming: Primary+. (Cmd+. on a Mac, Ctrl+. elsewhere). */
  val stopChord: Chord = Chord(".", primary = true)

  /** Whether the keyboard is on the screen, so Enter is a new line: a touch screen with no fine pointer (a phone, a
    * tablet). */
  def touchScreen(): Boolean = Platform.touchSupport() && !Platform.pointerSupport()

  private def slot(): Container = {
    val row = new Container
    row.layout @= Some(HorizontalLayout(Theme.density().of(4.0), middle = true))
    row
  }
}
