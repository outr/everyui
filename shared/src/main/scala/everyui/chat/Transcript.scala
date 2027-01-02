package everyui.chat

import everyui.async.Task
import everyui.clipboard.Clipboard
import everyui.component.{Component, Container, Link, OnScreen, Row, Sight}
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent, Pointer}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.kit.Spinner
import everyui.list.{ListKeys, ListPoint, ListRow, VirtualList}
import everyui.log.AnsiText
import everyui.markdown.{MarkdownLine, MarkdownPlain}
import everyui.menu.{Menu, MenuItem}
import everyui.render.Platform
import everyui.seam.{Action, ActionProvider, Actions, Decorator, Keys, Part, Placement, Policy, Stack}
import everyui.theme.Theme
import reactify.*
import scala.concurrent.duration.{DurationInt, FiniteDuration}

/** A conversation's entries, oldest at the top, as a chat shows them: messages in bubbles (one's own at the end edge,
  * everybody else's at the start under their avatar and name, a run by the same author grouped), tool calls and
  * reasoning as lines that open, notes centred between them, a separator where the day changes (`dayMarkers`), and the
  * app's own components in the flow. Only what shows is made (a `VirtualList`, each row as tall as it draws), so a
  * history of thousands scrolls as easily as a screenful.
  *
  * `entries` is the app's: it adds to it and changes entries in place, and the transcript follows. While the newest
  * entry is in view the transcript stays at the bottom as entries arrive and a streaming message grows; scrolled up, it
  * stays where it is, and a "Jump to latest" control (with how many have arrived meanwhile) takes it back down, as
  * reaching the bottom does. Near the top it asks `loadOlder` for earlier entries, puts them before the rest without
  * moving what is on the screen, and shows a spinner while they come; an empty answer means there are no more.
  * `reveal` takes it to an entry by its id (the first unread, a search's hit), fetching earlier ones until it is there.
  *
  * The transcript takes the focus: Up and Down move through the entries (scrolling through one taller than the view a
  * line at a time), Page Up and Page Down scroll a page, Home and End go to either end, and Enter opens or closes a tool
  * call or reasoning, or goes into the app's component (Right and Left open and close, as a tree's do). A new message
  * from somebody else is read out politely by a screen reader once it is whole.
  *
  * A message's words can be selected (`Component.selectable`, where the platform selects text): a drag selects them,
  * across lines and on across messages, and Ctrl or Command+C copies them, while a click still puts the cursor on the
  * message it lands on. With nothing selected, Ctrl or Command+C copies the message under the cursor; Ctrl or
  * Command+A selects every word, as Select all does. The context menu (the secondary button, the menu key, a long
  * press, OK held) offers what `menu` says for the entry, by default on a message Copy (the words selected), Copy
  * message and Select all (`menuFor`), led over a link by its own entries (`menuAt`: Copy link address); over an entry
  * it offers nothing for the browser's own shows, and over a link of an address too unless the app asks for its own
  * there (`Link.appMenu`).
  * A message copied whole goes on the clipboard as clean HTML and as plain prose (`MessageAction.copy`), so it pastes
  * into an email as its words rather than its Markdown, its words being its text unless the app gives others
  * (`copyText`); words selected on the web copy the same way, as they are drawn (`Component.copyAs`).
  *
  * Beside a message, a small row of buttons offers what `messageActions` says for it, by default Copy message where
  * there is a clipboard (`actionsFor`): beside the one the pointer rests on, else, with the focus on the transcript, the
  * one under its cursor (where a tap puts it). There is one row of them, drawn over the rows (`MessageActions`), so
  * nothing moves as it comes and goes. The forward arrow on a message goes onto them (Tab too, in the page's order,
  * after what the rows hold); an arrow out of them, Escape or Back, back to the message.
  * The app's own actions on a message (`ChatEntry.Message.actions`) show under it, always: the forward arrow goes onto
  * them first, and on past the last onto the buttons beside it.
  *
  * Where the app says which entries start a turn (`turnHeader`: the person's messages, say), a compact header over the
  * top edge names the turn the entries at the top belong to while its start is scrolled out of sight above, and takes
  * the transcript back to it when pressed (`TurnHeaderView`). It is drawn over the rows, so nothing moves as it comes
  * and goes.
  *
  * `render` makes a message's words from its text and the widest they may be: Markdown by default
  * (`MessageMarkdown.render`), as narrow as a short reply, or plain text (`MessageText.plain`). A render of the app's
  * own keeps the mentions and a message's highlights wherever its words hold Markdown: a `MessageMarkdown` or a
  * `MarkdownView` among what it holds when made, or the one it names by mixing in `MessageWords`.
  *
  * {{{
  *   val entries = Var(Vector.empty[ChatEntry])
  *   val transcript = new Transcript(entries, loadOlder = Some(() => history.before(entries().headOption)))
  *   transcript.size.width := panel.size.width()
  *   transcript.size.height := panel.size.height()
  *   entries @= entries() :+ ChatEntry.message("m1", ada, self = false, "Hello")
  * }}} */
class Transcript(val entries: Var[Vector[ChatEntry]],
                 val loadOlder: Option[() => Task[Vector[ChatEntry]]] = None,
                 val render: (Val[String], Val[Double]) => Component = MessageMarkdown.render) extends Container {
  /** The names a message mentions as "@" and the name ("@Ada", "@Matt Hicks", whatever its case), drawn in the mention
    * colour on a faint wash where its words are Markdown (the default `render`, or any holding Markdown:
    * `MessageWords`), not in code or a link (`everyui.markdown.Mentions`): the conversation's people, say, given again
    * as they come and go. */
  val mentions: Var[Set[String]] = own(Var(Set.empty[String]))
  /** What a press on a mention does (a click, a tap, or Enter on the paragraph it is in), with whom it names, the
    * entry and the words it was pressed in (`MentionPressed`): none, and a mention is only drawn. */
  val onMention: Var[Option[MentionPressed => Unit]] = own(Var(None))
  // the words of `entry` as `render` makes them, following `mentions` and `onMention` wherever they hold Markdown
  // (`MessageWords`), not only where they are the default's. A message's, drawn in `row`, are told what shows of the row
  // as they are made, so that very long ones are made from there (`MarkdownView.slice`)
  private def words(entry: ChatEntry, row: Option[ChatRow] = None): (Val[String], Val[Double]) => Component = (text, widest) => {
    val made = row match {
      case Some(r) => Sight.during(list.sightOf(r, () => widest.get))(render(text, widest))
      case None => render(text, widest)
    }
    MessageWords.markdownOf(made).foreach { v =>
      v.mentions := mentions()
      v.onMention := onMention().map(f => (name: String, at: Component) => f(MentionPressed(name, entry, at)))
    }
    made
  }
  /** What it draws for its messages, tool calls and turn header (`TranscriptParts`): `Transcript.parts`, the app's,
    * until it is given its own. Changed, its rows are drawn again. */
  val parts: TranscriptParts = Transcript.parts.derive(this)
  /** What goes over its messages' words and under their bubbles (`MessageView.over` and `under`, the app's, until it
    * is given its own). Changed, its rows are drawn again. */
  val over: Stack[MessageCtx] = MessageView.over.derive(this)
  val under: Stack[MessageCtx] = MessageView.under.derive(this)
  /** The pieces its messages are drawn of (`MessageParts`: face, header, words, bubble, foot): `MessageView.parts`, the
    * app's, until a part is given its own. Changed, its rows are drawn again. */
  val messageParts: MessageParts = MessageView.parts.derive(this)
  /** How its messages are drawn and laid out, and where its other rows sit (`ConversationLook`):
    * `Transcript.conversationLook`, the app's, until it is given its own (`Transcript.looks.plainRows`, say). Changed,
    * the rows in view are drawn again, the heights of those out of view guessed again under it (`estimate`), the top
    * one in view kept where it is, or the newest at the bottom where it was. */
  val conversationLook: Policy[ConversationLook] = own(Policy.follow(Transcript.conversationLook))
  /** Its messages' keys (`MessageView.keys`) and their answers' (`QuickReplies.keys`), following every one's: to rebind,
    * unbind or add to in this transcript alone. Made the first time a key asks. */
  lazy val messageKeys: Keys[MessageView.KeyCtx] = MessageView.keys.derive()
  lazy val replyKeys: Keys[QuickReplies.KeyCtx] = QuickReplies.keys.derive()
  /** How its messages' bubbles are drawn as they stand (`BubbleTone`): `Transcript.bubbleTone`, the app's, until it is
    * given its own. */
  val bubbleTone: Policy[ChatEntry.Message => BubbleTone] = own(Policy.follow(Transcript.bubbleTone))
  /** How long what it makes for an entry lives, and when it is made again (`EntryLifecycle`): `Transcript.entryLifecycle`,
    * the app's, until it is given its own. */
  val entryLifecycle: Policy[EntryLifecycle] = own(Policy.follow(Transcript.entryLifecycle))
  /** Whether a separator names the day wherever it changes between entries. */
  val dayMarkers: Var[Boolean] = own(Var(true))
  /** How long after the message before it a message by the same author leads a group again, with its name, face and
    * time (`Grouping.leads`): measured between neighbours, never from the group's first message. None never parts a
    * run by time. `Transcript.defaults.groupGap` (5 minutes) until it is given its own. Changed, its rows are grouped
    * again. */
  val groupGap: Policy[Option[FiniteDuration]] = own(Policy.follow(Transcript.defaults.groupGap))
  /** Which entries lead a group (the avatar, the name and the time), handed the entry before (none for the first) and
    * the entry, each with the app's own data: `Transcript.defaults.grouping` until it is given its own; EveryUI's
    * (`Grouping.standard`) by author, direction and `groupGap`. Asked again for the rows a change of the entries
    * touches (earlier ones put above, one put in between) and, changed while shown, for every row, drawn again where it
    * leads otherwise than it did.
    * {{{
    *   transcript.grouping @= ((before, entry) => true)   // every message with its name and time
    * }}} */
  val grouping: Policy[(Option[ChatEntry], ChatEntry) => Boolean] = own(Policy.follow(Transcript.defaults.grouping))
  /** Whether a message in a group, not its first, shows its own time small and muted at the bubble's trailing foot
    * (in the room its last line leaves, else beside its words or on a line of its own), once its words are whole:
    * `Transcript.defaults.footTimes` (on) until it is given its own. Changed, its rows are drawn again. */
  val footTimes: Policy[Boolean] = own(Policy.follow(Transcript.defaults.footTimes))
  /** Where a message's mark (`ChatEntry.Message.mark`) stands: after its time (`MarkPlace.Beside`), or just under its
    * bubble's bottom corner on the message's own side (`MarkPlace.Under`), the time staying where it is. Under, a
    * message takes the room for a mark only while it has one; one that comes or goes while somebody's finger is on the
    * rows, or they are being scrolled, takes it or gives it back once they are still. `Transcript.defaults.markPlace`
    * (beside) until it is given its own. Changed, its rows are drawn again. */
  val markPlace: Policy[MarkPlace] = own(Policy.follow(Transcript.defaults.markPlace))
  /** Whether a note with a time (`ChatEntry.Marker.time`) shows it after its words ("… restarted while idle · 7:02 AM"):
    * `Transcript.defaults.markerTimes` (on) until it is given its own. Changed, its rows are drawn again. */
  val markerTimes: Policy[Boolean] = own(Policy.follow(Transcript.defaults.markerTimes))
  /** How many lines of a tool call's `body` show before it is opened. */
  val bodyLines: Var[Int] = own(Var(3))
  /** Whether a tool call's summary too long for its line is cut to one line with an ellipsis, its words whole in a tip,
    * rather than wrapped within its card (off, the default: words wrap unless an app asks otherwise). */
  val oneLineSummaries: Var[Boolean] = own(Var(false))
  /** Whether messages' words (and tool calls' bodies) are plain text, said as they are, a terminal's escapes taken out
    * (`AnsiText.unescaped`): on for a transcript given `render = MessageText.plain`. Off, the default, they are
    * Markdown, as `MessageMarkdown` draws them, and said as their words (`MarkdownPlain.spoken`): no fences, marks or
    * escapes. */
  val plainText: Var[Boolean] = own(Var(false))
  /** Whether a new message from somebody else is read out by a screen reader. */
  val announces: Var[Boolean] = own(Var(true))
  /** The clock "5m" and a live elapsed time follow, moving on while this is on the screen. */
  val ticker: Ticker = Ticker.of(this, 1.0)
  /** Whether it is kept at the newest entry, and how many have arrived below while it is not. */
  val pin: BottomPin = new BottomPin()
  /** What a press on a message's avatar or author's name does (a click, a tap, or the author's entry in its context
    * menu): the app's handler, or with none their picture over the screen (`AuthorPressed.showPicture`), where they
    * have one. */
  val onAuthor: Var[Option[AuthorPressed => Unit]] = own(Var(None))
  /** What the context menu on an entry offers: `menuFor` unless the app says otherwise; nothing, no menu. */
  val menu: Var[ChatEntry => List[MenuItem]] = own(Var((e: ChatEntry) => menuFor(e)))
  /** What the context menu offers where it is asked for (`ListPoint`: the entry, the place, and the link the pointer is
    * on in its words, `ListPoint.link`): `menuOf` unless the app says otherwise, the link's entries (Copy link address)
    * ahead of `menu`'s for the entry; nothing, no menu. An app that offers its own for the link under the pointer
    * gives its function here, or adds them to `Link.menuActions`. */
  val menuAt: Var[ListPoint[ChatEntry] => List[MenuItem]] = own(Var((p: ListPoint[ChatEntry]) => menuOf(p)))
  /** What the small row of buttons beside a message offers (`MessageActions`): `actionsFor` unless the app says
    * otherwise (Retry, Quote, Edit as well); nothing, no buttons. Asked of messages only. */
  val messageActions: Var[ChatEntry => List[MessageAction]] = own(Var(ownActions))
  /** What can be done to its messages, one list for the buttons beside a message, its context menu and its ⋮ (those
    * placed in the menu, `Placement`: by default the providers' whose ids start "menu.", `Transcript.inMenu`):
    * `Transcript.messageActions`, the app's, which it follows until given its own providers. `messageActions` and `menu` read it unless the app gives them functions of their own. */
  val entryActions: Actions[MessageCtx] = Transcript.messageActions.derive(this)
  /** Whether the buttons beside a message end with a ⋮ holding its context menu's actions (off: no pixel moves unless
    * an app asks). */
  val messageMore: Policy[Boolean] = own(Policy.follow(Transcript.messageMore))
  /** The words a message is copied as, wherever the transcript copies one whole: Copy message beside it
    * (`actionsFor`) and in its context menu (`menuFor`), and Ctrl or Command+C with no words selected; and Copy as
    * Markdown where the app offers it with `copiedText`. Its text as it was written by default; an app that draws
    * marks of its own into the words (a link to a file, say) gives the text it wants copied in their place. It is asked
    * as the copy is made, so a streaming message copies as far as it has come. Copy message reads what it gives as
    * Markdown (clean HTML and prose, `MessageAction.copy`), Copy as Markdown puts it on the clipboard as it is. Words
    * selected are copied as they are drawn, not through this. */
  val copyText: Var[ChatEntry.Message => String] = own(Var((m: ChatEntry.Message) => m.text()))
  /** Whether messages' reactions (`ChatEntry.Message.reactions`) show under them, a click on one adding the person's or
    * taking it away, and the buttons beside a message offer Add reaction (an emoji picker): what is pressed is heard
    * (`onReact`), and the app updates `reactions` from its store. Off, the default: a transcript of an app with none (a
    * guest's) shows nothing of them. */
  val reactionsEnabled: Var[Boolean] = own(Var(false))
  /** Why reactions cannot be added or taken away for now, where they show (`reactionsEnabled`): Some(reason) ("Reactions
    * are not kept in an encrypted conversation yet") keeps every control in its place, drawn out of use (`Theme.dim`),
    * says "Add reaction: <reason>" for the button beside a message and the "+" under it (their tooltips, and what a
    * screen reader hears), makes Add reaction a disabled entry with the reason under it wherever it is in a menu
    * (`reactionItem`), and answers a press on any of them, or on a reaction already there (which still shows, and
    * whose press would add or take away the person's), with the reason in a toast (`Toast.show`), nothing heard on
    * `onReact`. None, the default, they are as `reactionsEnabled` has them. It wins over `reactionsEnabled` being on;
    * with that off nothing shows, as before. Changed, what is on the screen follows where it is, no row made again. */
  val reactionsUnavailable: Var[Option[String]] = own(Var(None))
  /** A reaction pressed: added (`on`) or taken away, on which message. */
  val onReact: Channel[Reacted] = Channel[Reacted]
  /** Whether room is kept at the start edge for the entries' rails (`ChatEntry.rail`), so the rows line up whether or
    * not theirs has one: on for a conversation of threads or topics, before it shows (turned on later, the rows draw a
    * little narrower, the one at the top of the view kept where it is). Off, the default, the rows are as they always
    * were, and a rail is drawn in the margin they keep anyway. Narrower than a phone's (`Transcript.narrow`) no room is
    * kept either way: the rails draw in that margin, and the rows keep all the width. */
  val rails: Var[Boolean] = own(Var(false))
  // the room it lays its rows out with (`Transcript.defaults.look`), read as it is made
  private[chat] val transcriptLook: TranscriptLook = Transcript.defaults.look()
  // the room kept for the rails, at the start edge (none on a phone: they draw in the side margin)
  /** The room an app's own drawing before every row takes (`parts.gutter`): none by default, the rows as they were. */
  val gutterWidth: Var[Double] = own(Var(0.0))
  private[chat] val gutter: Val[Double] = own(Val(math.max(transcriptLook.gutter(size.width(), rails()), gutterWidth())))
  /** Whether earlier entries are being fetched. */
  val loading: Var[Boolean] = own(Var(false))
  /** How far above what shows the earlier entries are asked for (`loadOlder`) while it is scrolled up, in its own
    * heights: 3 by default, so that a page that takes a second is there before a fast scroll is. At rest, as it opens,
    * they are asked for within one (and `Transcript.loadAhead`), so that a conversation opened and only read at its end
    * asks for no more than it did. */
  val olderAhead: Var[Double] = own(Var(3.0))
  /** Whether `loadOlder` has said there is nothing earlier. */
  val exhausted: Var[Boolean] = own(Var(loadOlder.isEmpty))
  /** Who is at work, each a row at the end, after the newest entry (`WorkingView`, as `ChatView.workingInline` has
    * it): their avatar and name, for how long, what they are doing (cut to `workingLines` lines until opened) and a
    * control to cancel it where it can be. Empty by default. They are not entries: kept at the bottom while it is
    * pinned, as entries are, but never counted as new, read out as they arrive, offered a menu or copied. */
  val working: Var[Vector[Working]] = own(Var(Vector.empty))
  /** How many lines of what somebody at work is doing show before Show more. */
  val workingLines: Var[Int] = own(Var(3))
  /** How many lines of the detail on what somebody at work is doing (`Working.detail`) show before its own Show more. */
  val workingDetailLines: Var[Int] = own(Var(WorkingView.detailLines))
  /** Whether, as a row of `working` goes, the room it took is kept under the last entry, handed that entry, rather than
    * everything above coming down by the row's height: for an entry with something to press (a card's buttons), which
    * would move just as somebody presses. `Transcript.defaults.keepsWorkingRoom` (never) until it is given its own.
    *
    * What comes or grows there next takes from the room first, as tall as it draws, and only what does not fit moves
    * the rest: a row at work again (what a shorter one leaves stays), a new entry, the last entry growing.
    * It is never let go for time passing: only as the entry over it goes, or is changed or replaced by one this says no
    * to (it is asked again as `entries` change, and as what it reads in a `Var` does), as another row at work goes
    * under an entry it says no to, as the transcript's width or look changes, or, the part scrolled out of sight below,
    * by a scroll up. It is not an entry or a row: not counted as new (`BottomPin.unseen`), said, copied or reached
    * by the cursor; the bottom of the transcript is the end of it.
    * {{{
    *   transcript.keepsWorkingRoom @= (e => cards.waiting(e.id))   // under a card still to be answered
    * }}} */
  val keepsWorkingRoom: Policy[ChatEntry => Boolean] = own(Policy.follow(Transcript.defaults.keepsWorkingRoom))
  // the entry the room of a row at work that went is kept under, and whether it is still to be, as the policy says now
  private val roomFor: Var[Option[ChatEntry]] = own(Var(None))
  private val roomStays: Val[Boolean] = own(Val(roomFor().exists(e => keepsWorkingRoom()(e))))
  /** Which entries start a turn, and what the turn header says of each (`TurnHeader`): Some for an entry that starts
    * one (the person's message), None for the rest. With it, a compact header over the transcript's top edge
    * (`TurnHeaderView`) names the turn the topmost entry in view belongs to, the last entry at or above it that starts
    * one, while that entry is itself scrolled out of sight above; it is hidden while the entry shows, and above the
    * first turn. A press on it (a click, a tap, Enter or OK) takes the transcript back to the entry, gliding there
    * where it is near and motion is not asked to be less. Asked once of each entry, again where the entry is replaced
    * or this changes; a day's separator and a row for somebody at work are never asked. None, the default: no
    * header. */
  val turnHeader: Var[Option[ChatEntry => Option[TurnHeader]]] = own(Var(None))
  private val turnShown: Var[Option[ChatEntry]] = own(Var(None))
  /** The entry whose turn the header names, while it shows. */
  val turn: Val[Option[ChatEntry]] = turnShown

  // what the list shows: the entries with a separator for each day, then who is at work
  private val shown: Var[Vector[ChatEntry]] = own(Var(Vector.empty))
  // the entries with their separators, and who is at work, by their rows' keys
  private var dated: Vector[ChatEntry] = Vector.empty
  private var slots: Vector[WorkingSlot] = Vector.empty
  // (immutable maps: a Roku keeps one keyed by strings as an associative array, and has no mutable one)
  private var days: Map[String, ChatEntry.Marker] = Map.empty
  private var dayOfEntry: Map[String, Option[String]] = Map.empty
  // what is kept by entry, made once: the app's components, tool calls' details
  private var kept: Map[String, Component] = Map.empty
  /** How long what the transcript keeps for an entry (a tool call's details once opened, the app's own component of a
    * `ChatEntry.Custom`) may be out of sight, its row scrolled away, before it is let go: made again as it next shows,
    * through the entry's `details` or `make`, the call open or closed as it was (its `expanded`), and each scroll in it
    * (`everyui.component.ScrollContainer`, in the order they are in it) where it was. Two minutes by default
    * (`Transcript.evictDefault`), as memory is saved in EveryUI for every app; None keeps each until its entry leaves. What
    * holds the focus is never let go. An app whose component keeps what was typed or chosen in it only in the component
    * (not in the app's state) sets it to None, or makes it from that state again. Its rows go the same way once the
    * transcript has been off the screen that long (set aside, in a tab not shown, or made ahead and never shown: its
    * `ChatView`'s `prepare`), and are made again, at the bottom where it was, as it comes back. */
  val evictAfter: Var[Option[scala.concurrent.duration.FiniteDuration]] =
    own(Var[Option[scala.concurrent.duration.FiniteDuration]](Some(Transcript.evictDefault)))
  // when each kept by entry went out of sight (`Transcript.clock`), the scrolls of each let go, and when the timer
  // waiting for the next to fall due fires (Long.MaxValue: none waits)
  private var hidden: Map[String, Long] = Map.empty
  private var scrolls: Map[String, Vector[Double]] = Map.empty
  private var due: Long = Long.MaxValue
  // what a wait does as it falls due, held through this cell alone and emptied as this is taken apart: a wait cannot
  // be called off, and one still pending would keep the transcript and all it made alive until it fell due
  private val wake: Array[Option[Long => Unit]] = Array(Some((at: Long) => {
    if (due == at) due = Long.MaxValue
    sweep()
  }))
  // the entries that were first when earlier ones by the same author came in above them: they keep their header
  private var headed: Set[String] = Set.empty

  val list: VirtualList[ChatEntry] = new VirtualList[ChatEntry](shown, _.id, _ => "", Transcript.guess,
    measuredRows = true)(() => new ChatRow(this))

  /** The widest a message's bubble, a tool call or the app's component may be in a transcript this wide. */
  val widest: Val[Double] = own(Val(transcriptLook.widest(list.size.width() - gutter())))
  /** How wide its rows lay their entries out (its width less the room kept before them, `gutter`), read only: what an
    * app's own component in it is laid out against. */
  lazy val rowWidth: Val[Double] = own(Val(list.size.width() - gutter()))
  /** How wide an app's own component (`ChatEntry.Custom`) can be, read only: from where the messages' bubbles start
    * (after the avatars' column, or at the margin on a phone) to the margin at the end. It follows the transcript's
    * width, its rails and the look, so an app need not copy them (Voidcraft's `Cards.width`, its 600, 24 and 80). Both
    * are made the first time they are asked for. */
  lazy val cardWidth: Val[Double] = own(Val(math.max(0.0, rowWidth() - transcriptLook.indent(rowWidth()) - transcriptLook.side)))

  private[chat] val jump: JumpButton = new JumpButton(pin.unseen, () => toLatest())
  jump.visible := !pin.pinned() && entries().nonEmpty
  // in the bottom end corner, clear of the middle where the newest entry's buttons are (and gone once at the bottom)
  jump.position.left := ListRow.along(size.width() - transcriptLook.jumpMargin - transcriptLook.jumpSize,
    transcriptLook.jumpSize, size.width())
  jump.position.top := size.height() - transcriptLook.jumpSize - transcriptLook.jumpMargin

  /** The turn header (`turnHeader`), over the top edge of the rows. */
  val header: TurnHeaderView = new TurnHeaderView(() => turnShown().foreach(toTurn))
  header.position.left @= transcriptLook.headerSide
  header.position.top @= transcriptLook.headerInset
  header.size.width := math.max(0.0, size.width() - transcriptLook.headerSide * 2.0)

  private val spinner: Spinner = new Spinner(transcriptLook.spinner, () => Theme.accent())
  spinner.visible := loading()
  spinner.position.left := (size.width() - transcriptLook.spinner) / 2.0
  // (under the turn header, where it shows)
  spinner.position.top := (if (header.visible()) transcriptLook.headerInset + transcriptLook.headerHeight +
    transcriptLook.spinnerGap else transcriptLook.spinnerGap)
  spinner.semantics := Semantics("status", label = ChatWords.loadingOlder)

  list.size.width := size.width()
  list.size.height := size.height()
  list.estimate = (e: ChatEntry) =>
    if (Grouping.isWork(e)) Transcript.workGuess
    else {
      val across = list.size.width() - gutter()
      val look = conversationLook()
      val guessed = if (look.estimate eq ConversationLook.noEstimate) None else look.estimate(e, across)
      guessed.getOrElse(Transcript.estimate(e, across, bodyLines())) + markGuess(e)
    }
  // the room a mark under its bubble takes, near enough (`markPlace`)
  private def markGuess(e: ChatEntry): Double = e match {
    case m: ChatEntry.Message if markPlace() == MarkPlace.Under && m.markNow.nonEmpty => 15.0
    case _ => 0.0
  }
  list.semantics := Semantics("list", label = ChatWords.conversation)
  size.width @= 400.0
  size.height @= 400.0
  children ++= List(list, header, spinner, jump)
  // what is drawn over the rows scrolls them: a wheel turned with the pointer on the buttons beside a message, or on any of
  // these, went nowhere, and so did a finger's drag that began there
  List(header, spinner, jump).foreach(list.scrollsFrom)

  // ---- what shows ----

  /** Whether the entry at `index` of the list starts a group (by `grouping`), with the avatar and the name. The
    * entry that was the first there was keeps them when earlier ones by the same author come in above it, so nothing
    * that shows changes or moves as history arrives. */
  def leads(index: Int, entry: ChatEntry): Boolean = headed.contains(entry.id) ||
    leadsAfter(if (index > 0 && index <= list.count) Some(list(index - 1)) else None, entry)

  /** Whether `entry`, coming after `previous` (none for the first), starts a group by this transcript's rule
    * (`grouping`): EveryUI's (`Grouping.standard`) with this transcript's `groupGap`. */
  def leadsAfter(previous: Option[ChatEntry], entry: ChatEntry): Boolean = {
    val rule = grouping()
    if (rule eq Grouping.standard) Grouping.byAuthorAndGap(groupGap())(previous, entry) else rule(previous, entry)
  }

  /** How an entry is read out: a message by its author and words, a tool call by what it does, its aside and the
    * aside's hint, its body and how it stands; then its rail's `railLabel`, where it has one. A message's words, a
    * summary, an aside and a body are said as they read (`spoken`, `MarkdownLine.words`), not as the Markdown they
    * were written in. */
  def said(entry: ChatEntry): String = railed(entry, saidOf(entry, None))

  /** An entry's name to a screen reader, as its row has it: what `said` says, less what may follow a clock (a running
    * tool call's time, in its aside and the aside's hint), which would change the name each second and have a reader
    * say it again as it did. That is its description (`describedOf`), heard after the name, which is kept up to date
    * and not said again as it changes; the rest of the transcript keeps its clocks out of its names already (a
    * message's time, reasoning's and work's). */
  def named(entry: ChatEntry): String = named(entry, None)

  /** `named`, with a message's words as `words` gives them where it does (a row's, taken up at most every
    * `nameEvery` seconds while they stream in) rather than as they are. */
  private[chat] def named(entry: ChatEntry, words: Option[String]): String = entry match {
    case a: ChatEntry.Activity => railed(a, activitySaid(a, ""))
    case _ => railed(entry, saidOf(entry, words) + timeSaid(entry))
  }

  // when a message or a note was, after its words in its row's name, once: a message's once its words are whole, with
  // the words of its mark (`ChatEntry.Message.mark`) after it, a
  // note's where it shows it (`markerTimes`); as the time of day, dated on another day (`ChatTime.said`), which does not
  // count up as "5m" does, so the name holds still as the clock moves on
  private def timeSaid(entry: ChatEntry): String = entry match {
    case m: ChatEntry.Message if !m.streaming() =>
      m.time.map(at => ", " + ChatTime.said(at, Transcript.clock())).getOrElse("") +
        m.markNow.map(_.words).filter(_.nonEmpty).map(", " + _).getOrElse("")
    case m: ChatEntry.Marker if m.time.nonEmpty && markerTimes() && !Grouping.isDay(m) && !Grouping.isWork(m) =>
      ", " + ChatTime.said(m.time.get, Transcript.clock())
    case _ => ""
  }

  /** What a screen reader hears of an entry after its name (`named`): a tool call's aside and the aside's hint, said as
    * they read; nothing for the rest. */
  def describedOf(entry: ChatEntry): String = entry match {
    case a: ChatEntry.Activity => (if (a.aside().isEmpty) "" else MarkdownLine.words(a.aside())) +
      (if (a.aside().isEmpty || a.asideHint().isEmpty) "" else ", ") + a.asideHint()
    case _ => ""
  }

  // the entry's words, then its rail's label, where it has one
  private def railed(entry: ChatEntry, words: String): String = {
    val label = entry.railLabel()
    if (label.isEmpty) words else words + ", " + label.get
  }

  // a tool call by what it does, then what is `described` of it, its body and how it stands
  private def activitySaid(a: ChatEntry.Activity, described: String): String = MarkdownLine.words(a.summary()) +
    (if (described.isEmpty) "" else ", " + described) +
    (if (a.body().isEmpty) "" else ": " + spoken(a.body())) + ", " + ActivityView.said(a.status())

  private def saidOf(entry: ChatEntry, words: Option[String]): String = entry match {
    case w: ChatEntry.Marker if Grouping.isWork(w) => slotOf(w).map { s =>
      val work = s.working()
      // (the detail after what they are doing, where there is any)
      work.who.name + ", " + ChatWords.busy + ", " + work.what + work.detail.map(d => ", " + d).getOrElse("")
    }.getOrElse("")
    case m: ChatEntry.Message =>
      val text = words.getOrElse(m.text())
      val marked = highlightsOf(m, text)
      val asks = MessageView.label(m.attentionNow).map(MessageView.counted(_, marked.size))
        .getOrElse(Attention.said(m.attentionNow))
      // (where it goes or came from after its author: "Ada, Reply to everyui: …")
      m.author.name + m.directionNow.map(d => ", " + MessageDirection.said(d)).getOrElse("") + ": " +
        spoken(text) + (if (asks.isEmpty) "" else ", " + asks) +
        marked.map(", " + _.said).mkString
    case a: ChatEntry.Activity => activitySaid(a, describedOf(a))
    case t: ChatEntry.Thinking => t.done().map(d => ChatWords.thoughtFor(ChatTime.span(d))).getOrElse(ChatWords.thinking)
    case m: ChatEntry.Marker => m.text()
    case _: ChatEntry.Custom => ""
  }

  // the highlights of `m` found in its words (`ChatEntry.Message.highlights`), in order: none, unless it has some
  private def highlightsOf(m: ChatEntry.Message, text: String): Vector[MessageHighlight] = {
    val all = m.highlightsNow
    if (all.isEmpty || plainText()) Vector.empty
    else all.zip(everyui.markdown.Passages.found(text, all.map(_.passage))).collect { case (h, true) => h }
  }

  /** `c`, a part of the entry `entryId`'s view (a highlighted passage), brought into view: left where it is where it
    * shows whole, clear of what is drawn over the rows (`coveredAt`: the turn header; "Jump to latest" at the foot) with
    * a little room; else centred in what they leave of the view, or its top shown where it is taller than that, as near
    * as the rows go. The transcript is let go of the bottom where it moves. */
  private def revealIn(entryId: String, c: Component): Unit = {
    val i = list.indexOf(entryId)
    list.rowAt(i).foreach { row =>
      val room = transcriptLook.revealRoom
      val h = list.size.height()
      val top = list.top(i) + (c.absoluteTop - row.absoluteTop)
      val tall = c.size.height()
      // (the jump button, in the foot's end corner, shows once the transcript is let go of the bottom)
      val below = transcriptLook.jumpSize + transcriptLook.jumpMargin
      val now = list.offset()
      val shows = top >= now + coveredAt(now) + room && top + tall <= now + h - below - room
      if (!shows) {
        val (to, _) = clearOf { covered =>
          val free = h - covered - below
          if (tall + room * 2.0 > free) top - covered - room else top + tall / 2.0 - covered - free / 2.0
        }
        pin.letGo()
        list.stopFling()
        list.scrollTop(to)
        pin.scrolled(list.offset(), furthest)
      }
    }
  }

  /** How much of the view's top, with the rows scrolled to `offset`, is hidden by what is drawn over them: the turn
    * header where it would show there (`turnHeader`). What a reveal brings into view goes below it. (The spinner over
    * the rows while earlier entries load is passed over: it leaves as they come.) */
  private[chat] def coveredAt(offset: Double): Double =
    if (turnAt(offset).nonEmpty) transcriptLook.headerInset + transcriptLook.headerHeight else 0.0

  // where to scroll for `place(covered)`, and the `covered` top it is placed under: the turn header comes and goes as
  // the rows move, so the place worked out without it where it would not show there, else the place under it
  private def clearOf(place: Double => Double): (Double, Double) = {
    val none = coveredAt(-1.0)
    val bare = place(none)
    if (coveredAt(bare) <= none) (bare, none)
    else {
      val covered = coveredAt(bare)
      (place(covered), covered)
    }
  }

  /** `text`, a message's words or a tool call's body, as a screen reader is given it: its Markdown's words
    * (`MarkdownPlain.spoken`), or where the words are `plainText`, them as they are less a terminal's escapes. */
  def spoken(text: String): String = if (plainText()) AnsiText.unescaped(text) else MarkdownPlain.spoken(text)

  /** The view for `entry` in `row`, which is taken apart again when the row moves on: a message and a tool call as
    * their parts draw them (`parts`). */
  private[chat] def viewFor(entry: ChatEntry, leading: Boolean, row: ChatRow): Component = entry match {
    case m: ChatEntry.Message =>
      val ctx = new MessageCtx(m, leading, Some(this), () => row.inner)
      ctx.row = Some(row)
      row.hand(ctx)
      parts.message(ctx)
    case a: ChatEntry.Activity =>
      val ctx = new MessageCtx(a, leading, Some(this), () => row.inner)
      ctx.row = Some(row)
      row.hand(ctx)
      parts.activity(ctx)
    case t: ChatEntry.Thinking => drawnBy(parts.thinking, Transcript.ownThinking, t, leading, row)(thinkingView(t, row))
    case w: ChatEntry.Marker if Grouping.isWork(w) && slotOf(w).nonEmpty =>
      drawnBy(parts.working, Transcript.ownWorking, w, leading, row)(workingView(w, row))
    // (a day's separator by its own part where the app changed it; else as a note, as it always was)
    case d: ChatEntry.Marker if Grouping.isDay(d) && !dayAsMarker =>
      parts.day(new DayCtx(d.id.substring(Grouping.dayKey("").length), d, this, () => row.inner))
    case m: ChatEntry.Marker => drawnBy(parts.marker, Transcript.ownMarker, m, leading, row)(markerView(m, row))
    case c: ChatEntry.Custom => drawnBy(parts.custom, Transcript.ownCustom, c, leading, row)(customView(c, row))
  }

  // what `part` draws for `e` in `row`: EveryUI's own (`plain`) at once where the part is as EveryUI made it, so a
  // transcript no app has changed makes nothing more for the entry; else the part handed it
  private def drawnBy(part: Part[MessageCtx], own: MessageCtx => Component, e: ChatEntry, leading: Boolean,
                      row: ChatRow)(plain: => Component): Component =
    if (part.all.isEmpty && (part.render() eq own)) plain
    else {
      val ctx = new MessageCtx(e, leading, Some(this), () => row.inner)
      ctx.row = Some(row)
      part(ctx)
    }

  // whether a day's separator is drawn as a note (`parts.marker`), as before `parts.day`: while that part is as
  // EveryUI made it
  private def dayAsMarker: Boolean = parts.day.all.isEmpty && (parts.day.render() eq Transcript.ownDay)

  /** EveryUI's own separator naming a day (`parts.day`'s default `render`): a note (`MarkerView`). */
  private[chat] def dayView(c: DayCtx): Component =
    new MarkerView(c.entry, c.width, if (markerTimes()) Some(ticker.now) else None, !dayMarkers())

  /** Where the row for `e` puts its view under the conversation's look (`ConversationLook.rows`): as it is, for a
    * message (its layout places it) and wherever the look moves nothing. */
  private[chat] def rowPlace(e: ChatEntry): RowPlace = {
    val places = conversationLook().rows
    if (places eq RowPlaces.asIs) RowPlace.asIs else places.of(e)
  }

  /** EveryUI's own views of reasoning, somebody at work, a note and the app's component (`parts.thinking`, `working`,
    * `marker` and `custom`'s default `render`), in the row `ctx` is drawn in. */
  private[chat] def thinkingView(t: ChatEntry.Thinking, row: ChatRow): Component = new ThinkingView(t, row.inner, ticker.now)
  private[chat] def markerView(m: ChatEntry.Marker, row: ChatRow): Component =
    new MarkerView(m, row.inner, if (markerTimes()) Some(ticker.now) else None, !dayMarkers())
  private[chat] def customView(c: ChatEntry.Custom, row: ChatRow): Component = new CustomView(made(c), row.inner, list)
  private[chat] def workingView(w: ChatEntry.Marker, row: ChatRow): Component = {
    val s = slotOf(w).get
    val view = new WorkingView(s, row.inner, ticker.now, workingLines(),
      () => pressAuthor(AuthorPressed(s.working().who, None)), AuthorPressed.answers(s.working().who, onAuthor()),
      workingDetailLines(), row.faceInLine)
    view.exitFocus(Key.ArrowUp, list)
    view.exitFocus(Key.ArrowDown, list)
    view
  }

  /** What `parts.gutter` draws in the room before `row` for `e`, where the app draws something there. */
  private[chat] def gutterFor(e: ChatEntry, leading: Boolean, row: ChatRow): Option[Component] =
    if (parts.gutter.all.isEmpty && (parts.gutter.render() eq Transcript.noGutter)) None
    else {
      val ctx = new MessageCtx(e, leading, Some(this), () => row.inner)
      ctx.row = Some(row)
      Some(parts.gutter(ctx))
    }

  /** EveryUI's own view of a message (`parts.message`'s default `render`), in the row `ctx` is drawn in. */
  private[chat] def messageView(ctx: MessageCtx): MessageView = ctx.entry match {
    case m: ChatEntry.Message =>
      val row = ctx.row.get
      new MessageView(m, ctx.leads, row.inner, ticker.now, words(m, Some(row)), !dayMarkers(),
        () => pressAuthor(AuthorPressed(m.author, Some(m.id))), AuthorPressed.answers(m.author, onAuthor()),
        reactionsEnabled(), (emoji: String, on: Boolean) => onReact @= Reacted(m.id, emoji, on),
        (at: Component) => pickReaction(m, at), (s: String) => if (announces()) Platform.announce(s), Some(list),
        () => toBar(m), () => row.resay(), (c: Component) => revealIn(m.id, c), () => Platform.later(() => regroup()),
        highlighted = false, tone = bubbleTone(), over = over, under = under, context = Some(ctx),
        unavailable = reactionsUnavailable(), refused = (why: String) => Transcript.refuse(why),
        footTime = footTimes(), conversation = conversationLook(), pieces = messageParts,
        markPlace = markPlace(), still = (change: () => Unit) => list.whenStill(change))
    case _ => throw new IllegalArgumentException("not a message: " + ctx.entry.id)
  }

  /** EveryUI's own view of a tool call (`parts.activity`'s default `render`), in the row `ctx` is drawn in. */
  private[chat] def activityView(ctx: MessageCtx): ActivityView = ctx.entry match {
    case a: ChatEntry.Activity =>
      val row = ctx.row.get
      val v = new ActivityView(a, row.inner, () => a.details.map(make => keep(a, make)), words(a), bodyLines(),
        row.current() && row.cursorShown(), oneLineSummaries())
      ctx.activityDrawn = Some(v)
      v
    case _ => throw new IllegalArgumentException("not a tool call: " + ctx.entry.id)
  }

  private def made(c: ChatEntry.Custom): Component = keep(c, c.make)

  // what each entry's kept component was made for (`EntryLifecycle.version`), where it says anything, and the entries
  // whose component is to be made again however it was made (`remake`)
  private var versions: Map[String, Any] = Map.empty
  private var stale: Set[String] = Set.empty

  // what was made for `entry`, made by `make` the first time, again once it has been let go (`evictAfter`), its
  // scrolls where they were, and again where it was made for another version of it (`entryLifecycle`)
  private def keep(entry: ChatEntry, make: () => Component): Component = {
    val id = entry.id
    if (hidden.contains(id)) hidden = hidden - id
    val life = entryLifecycle()
    val once = life.version eq EntryLifecycle.once
    val version: Any = if (once) () else life.version(entry)
    kept.get(id) match {
      case Some(c) if !stale.contains(id) && (once || versions.get(id).contains(version)) => c
      case was =>
        // (made again: what was made before let go)
        was.foreach { old =>
          kept = kept - id
          old.dispose()
        }
        stale = stale - id
        // (taken out of its row as the row moves on, on purpose: `warnUndisposed` passes it by)
        val c = Component.heldAside(make())
        kept = kept.updated(id, c)
        if (once) { if (versions.nonEmpty) versions = versions - id }
        else versions = versions.updated(id, version)
        scrolls.get(id).foreach { at =>
          scrolls = scrolls - id
          Transcript.scrollBack(c, at)
        }
        c
    }
  }

  /** What the transcript keeps for entry `id` (the app's component of a `ChatEntry.Custom`, a tool call's details)
    * made again, now where its row shows (else as it next shows), whatever it was made for: an app's card whose content
    * changed under the same id. */
  def remake(id: String): Unit = if (kept.contains(id)) {
    stale = stale + id
    list.rowAt(list.indexOf(id)) match {
      case Some(r: ChatRow) => r.remake()
      case _ =>
        kept.get(id).foreach(_.dispose())
        kept = kept - id
        hidden = hidden - id
        scrolls = scrolls - id
        stale = stale - id
        versions = versions - id
    }
  }

  // what is kept for an entry made for another version of it than the entry now is made again (`entryLifecycle`)
  private def revisit(all: Vector[ChatEntry]): Unit = {
    val life = entryLifecycle()
    if (kept.nonEmpty && !(life.version eq EntryLifecycle.once)) all.foreach { e =>
      if (kept.contains(e.id) && !versions.get(e.id).contains(life.version(e))) remake(e.id)
    }
  }

  /** What is kept for entry `id`, where something is, gone out of sight: its row scrolled away. */
  private[chat] def hid(id: String): Unit = if (kept.contains(id)) {
    hidden = hidden.updated(id, Transcript.clock())
    sweep()
  }

  /** What is kept for each entry, by its id: a tool call's details, the app's own component. */
  private[chat] def keptNow: Map[String, Component] = kept

  // since when it has been off the screen (`Transcript.clock`; -1 while it is on it, or once its rows are let go):
  // its rows are let go once it has been off it for `evictAfter`, as what it keeps for an entry is, and made again (a
  // slice at a time on Android) as it comes back
  private var awaySince: Long = -1L
  private val screen: OnScreen = new OnScreen(this, on => if (on) {
    awaySince = -1L
    list.refresh()
  } else away())
  private def away(): Unit = {
    awaySince = Transcript.clock()
    sweep()
  }

  /** Its rows made now, off the screen, to be shown later (`ChatView.prepare`): let go, as a transcript set aside lets
    * them go, if it is not shown within `evictAfter`. */
  def prepare(): Unit = {
    list.prepare()
    if (!screen()) away()
  }

  // what has been out of sight for `evictAfter` let go, and a timer set for the next to fall due where none waits for
  // it sooner: one timer for them all, and none while nothing is to be let go
  private def sweep(): Unit = if (!takenApart && (hidden.nonEmpty || awaySince >= 0L)) evictAfter().foreach { d =>
    val now = Transcript.clock()
    var next = Long.MaxValue
    val life = entryLifecycle()
    // (what the app says is never to be let go, kept until its entry leaves, and never waited for)
    val all = if (life.evictable eq EntryLifecycle.always) hidden
      else hidden.filter { case (id, _) => entries().find(_.id == id).forall(life.evictable) }
    all.foreach { case (id, since) =>
      val held = kept.get(id).exists(c => Focus.focused().exists(f => Focus.within(f, c)))
      if (now - since >= d.toMillis && !held) {
        val c = kept(id)
        val at = Transcript.scrollsOf(c)
        if (at.exists(_ > 0.0)) scrolls = scrolls.updated(id, at)
        kept = kept - id
        hidden = hidden - id
        c.dispose()
      }
      // (one holding the focus looked at again a while later)
      else next = math.min(next, if (held) now + d.toMillis else since + d.toMillis)
    }
    // its rows, off the screen that long (set aside, or made ahead and never shown), unless the focus is in it
    if (awaySince >= 0L) {
      val held = Focus.focused().exists(f => Focus.within(f, this))
      if (now - awaySince >= d.toMillis && !held) {
        awaySince = -1L
        list.letGo()
      }
      else next = math.min(next, if (held) now + d.toMillis else awaySince + d.toMillis)
    }
    if (next < due) {
      due = next
      val h = wake
      Transcript.after(math.max(0L, next - now).toDouble / 1000.0, () => h(0).foreach(_(next)))
    }
  }

  private def dayOf(e: ChatEntry): Option[String] = {
    val known = dayOfEntry.getOrElse(e.id, null)
    if (known != null) known
    else {
      val day = e.time.map(ChatTime.dayOf)
      dayOfEntry = dayOfEntry.updated(e.id, day)
      day
    }
  }

  private def separator(day: String): ChatEntry = days.get(day) match {
    case Some(m) => m
    case None =>
      val m = new ChatEntry.Marker(Grouping.dayKey(day))
      m.text := ChatTime.dayName(day, ticker.now())
      days = days.updated(day, m)
      m
  }

  private var lastIds: Vector[String] = Vector.empty
  // the entries as last handed, those of them shown (each id once) and their ids together, and whether the days were
  // marked in them: what entries added at the end are taken onto, in place
  private var lastHanded: Vector[ChatEntry] = Vector.empty
  private var lastAll: Vector[ChatEntry] = Vector.empty
  private var idsHere: Set[String] = Set.empty
  private var datedWith = false

  private def reshow(): Unit = {
    val handed = entries()
    val same = VirtualList.leading(lastHanded, handed)
    val added = if (same == lastHanded.length && lastIds.nonEmpty && datedWith == dayMarkers()) handed.drop(same)
      else Vector.empty
    // entries added at the end, none under an id there is: taken onto what shows, so that an entry added to a long
    // transcript costs that entry, not every entry again
    if (added.nonEmpty && Transcript.fresh(added, idsHere)) {
      lastHanded = handed
      // (room under an entry others came after, and took all of, is done with)
      if (roomFor().nonEmpty && lastAll.lastOption.map(_.id) != roomFor().map(_.id) && list.roomBelow <= 0.0) letRoom()
      val from = dated.length
      lastAll = lastAll ++ added
      dated = if (datedWith) dated ++ Grouping.withDays(added, dayOf, separator, lastDay(lastAll.length - added.length))
        else dated ++ added
      added.foreach(e => idsHere = idsHere + e.id)
      showAll(from - 1)
      lastIds = lastIds ++ added.map(_.id)
      if (announces()) added.foreach(announce)
      pin.entries(lastIds)
    }
    else if (!(same == handed.length && same == lastHanded.length)) reshowAll(handed)
  }

  // the day of the last entry before `until` of those shown that falls on one
  private def lastDay(until: Int): Option[String] = {
    var i = until - 1
    var day: Option[String] = None
    while (i >= 0 && day.isEmpty) {
      day = dayOf(lastAll(i))
      i -= 1
    }
    day
  }

  private def reshowAll(handed: Vector[ChatEntry]): Unit = {
    // one row an id: an entry given twice (a page of history prepended again) is shown once, the first, so one
    // component is never drawn in two rows
    val handedIds = handed.map(_.id).toSet
    val all = if (handedIds.size == handed.length) handed else {
      Platform.log("transcript: " + (handed.length - handedIds.size).toString +
        " entries given again under an id already shown; shown once")
      var seen: Set[String] = Set.empty
      var once: Vector[ChatEntry] = Vector.empty
      handed.foreach(e => if (!seen.contains(e.id)) {
        seen = seen + e.id
        once = once :+ e
      })
      once
    }
    // entries replaced by others (another conversation), not added to: their history may go back further again
    if (lastIds.nonEmpty && !all.exists(_.id == lastIds.head)) exhausted @= loadOlder.isEmpty
    roomAgain(all)
    datedWith = dayMarkers()
    dated = if (datedWith) Grouping.withDays(all, dayOf, separator) else all
    showAll()
    val ids = all.map(_.id)
    // what arrived after the newest there was is read out; what came before it (earlier history) is not
    if (announces() && lastIds.nonEmpty) {
      val newest = BottomPin.lastIndex(ids, lastIds.last)
      if (newest >= 0) all.drop(newest + 1).foreach(announce)
    }
    lastIds = ids
    lastHanded = handed
    lastAll = all
    idsHere = handedIds
    pin.entries(ids)
    // what is kept for entries that have gone goes with them
    if (kept.nonEmpty || headed.nonEmpty || dayOfEntry.size > ids.length || scrolls.nonEmpty || versions.nonEmpty) {
      val here = idsHere
      val gone = kept.filter { case (id, _) => !here.contains(id) }
      if (gone.nonEmpty) {
        gone.values.foreach(_.dispose())
        kept = kept.filter { case (id, _) => here.contains(id) }
      }
      if (hidden.nonEmpty) hidden = hidden.filter { case (id, _) => here.contains(id) }
      if (versions.nonEmpty) versions = versions.filter { case (id, _) => here.contains(id) }
      if (stale.nonEmpty) stale = stale.filter(here.contains)
      if (scrolls.nonEmpty) scrolls = scrolls.filter { case (id, _) => here.contains(id) }
      if (dayOfEntry.size > ids.length) dayOfEntry = dayOfEntry.filter { case (id, _) => here.contains(id) }
      if (headed.nonEmpty) headed = headed.filter(here.contains)
    }
    // and what was made for another version of an entry than it now is made again
    revisit(all)
    // and a day no entry is on any longer loses its separator, which follows the clock
    if (days.nonEmpty) {
      val on = all.flatMap(e => dayOf(e).toList).toSet
      val gone = days.filter { case (day, _) => !on.contains(day) }
      if (gone.nonEmpty) {
        gone.values.foreach { m =>
          Component.unbind(m.text)
          Component.unbind(m.rail)
        }
        days = days.filter { case (day, _) => on.contains(day) }
        bridged = bridged.filter { case (id, _) => days.contains(id.substring(Grouping.dayKey("").length)) }
      }
    }
  }

  // (the separators from `from` on bridged: those before it are between the entries they were)
  private def showAll(from: Int = 1): Unit = {
    shown @= dated ++ slots.map(_.entry)
    bridge(from)
    // (the rows whose entry now follows another than it did asked again whether it leads: one put in between, one
    // taken out, earlier ones put above; a row whose entry leads as it did keeps its view)
    regroup()
  }

  private def slotOf(entry: ChatEntry): Option[WorkingSlot] = slots.find(_.entry eq entry)

  // who is at work, each kept by id (what they are doing changed in place), the rows shown again where who it is changed
  private def atWork(): Unit = {
    val now = working()
    val was = slots
    slots = now.map { w =>
      was.find(_.working().id == w.id) match {
        case Some(s) =>
          if (s.working() != w) s.working @= w
          s
        case None => new WorkingSlot(w)
      }
    }
    if (slots.map(_.entry.id) != was.map(_.entry.id)) {
      if (was.exists(s => !slots.exists(_ eq s))) leaveRoom()
      showAll()
      // (scrolled up by less than the row that went, it is at the bottom now, though nothing moved to say so)
      if (roomFor().nonEmpty && !pin.pinned() && !typing()) pin.scrolled(list.offset(), furthest)
    }
  }

  // ---- the room of a row at work that went (`keepsWorkingRoom`) ----

  // a row at work about to go: the room it takes kept under the last entry, where the policy says so of it
  private def leaveRoom(): Unit = lastAll.lastOption match {
    case Some(last) if keepsWorkingRoom()(last) =>
      if (list.keepRoom(last.id)) roomFor @= Some(last) else letRoom()
    case _ => letRoom()
  }

  private def letRoom(): Unit = if (roomFor().nonEmpty) {
    roomFor @= None
    list.letRoomGo()
  }

  // the entries about to be `all`: the policy asked again of the entry the room is under, as it is now, or of the one
  // that is last in its place; none where the entries are all gone, or another conversation's
  private def roomAgain(all: Vector[ChatEntry]): Unit = roomFor().foreach { was =>
    val here = all.find(_.id == was.id)
    val same = lastIds.nonEmpty && all.exists(_.id == lastIds.head)
    val holder = if (here.nonEmpty) here else if (same) all.lastOption else None
    holder match {
      case Some(e) if keepsWorkingRoom()(e) =>
        if (here.isEmpty) list.moveRoom(e.id, instead = !idsHere.contains(e.id))
        roomFor @= Some(e)
      case _ => letRoom()
    }
  }

  // a day's separator between two entries of one thread carries its rail on, so that the line runs through it unbroken
  // (bound once for the two it is between, so that a page of history binds only the separators it brings or moves)
  private var bridged: Map[String, (ChatEntry, ChatEntry)] = Map.empty
  private def bridge(from: Int): Unit = if (days.nonEmpty) {
    val s = shown()
    var i = math.max(1, from)
    while (i < s.length - 1) {
      val e = s(i)
      if (Grouping.isDay(e)) {
        val before = s(i - 1)
        val after = s(i + 1)
        if (!bridged.get(e.id).exists(b => (b._1 eq before) && (b._2 eq after))) {
          bridged = bridged.updated(e.id, (before, after))
          e.rail := {
            val r = before.rail()
            if (r.nonEmpty && r == after.rail()) r else None
          }
        }
      }
      i += 1
    }
  }

  private def announce(e: ChatEntry): Unit = e match {
    case m: ChatEntry.Message if !m.self =>
      if (!m.streaming()) Platform.announce(said(m))
      // once, when it is whole: a reaction kept on it until the transcript went held every message ever streamed
      else m.streaming.once(_ => Platform.announce(said(m)), (on: Boolean) => !on)
    case _ => ()
  }

  /** `pressed` answered: by the app's `onAuthor`, else their picture. */
  def pressAuthor(pressed: AuthorPressed): Unit = onAuthor().getOrElse(AuthorPressed.showPicture)(pressed)

  // the entry for a message's author in its menu, where a press on them does anything: the keyboard's and a remote's
  // way to them, the transcript being one stop for the focus
  // ---- copying ----

  /** The words `m` is copied as, as `copyText` gives them now: its text as it was written by default. What an app
    * hands `MessageAction.copyMarkdownSource` (or an action of its own) to copy as the transcript does. */
  def copiedText(m: ChatEntry.Message): String = copyText()(m)

  /** What a context menu on `entry` offers by default: on a message, where there is a clipboard, Copy (the words
    * selected, where the platform selects them: only while some are, as the Copy key copies them), Copy message (its
    * words, `copyText`'s, as `MessageAction.copy` puts them) and Select all (the words of the entries drawn), and
    * About the author (`onAuthor`) where a press on them does anything; nothing on anything else. */
  def menuFor(entry: ChatEntry): List[MenuItem] = entry match {
    case m: ChatEntry.Message =>
      // those placed in the menu (the "menu." providers' unless they say), a rule between one provider's and the next's
      entryActions.menu(contextOf(m))
    case _ => Nil
  }

  /** What a context menu asked for at `p` offers by default: the entries for the link the pointer is on (`p.link`, by
    * `Link.menuActions`: Copy link address), a rule, then `menu`'s for the entry (on a group of work, only the link's). */
  def menuOf(p: ListPoint[ChatEntry]): List[MenuItem] =
    Link.menuOver(p.link, if (Grouping.isWork(p.item)) Nil else menu()(p.item))

  // a message as its actions are handed it
  private def contextOf(m: ChatEntry.Message): MessageCtx = new MessageCtx(m, false, Some(this), () => widest())

  // EveryUI's own context menu on `m` (`Transcript.messageActions`' "menu.copy" and "menu.author")
  private[chat] def copyMenu(m: ChatEntry.Message): List[Action] = if (!Clipboard.copies) Nil else {
    val whole = Action.worded("menu.copyMessage", ChatWords.copyMessage)(() => MessageAction.copy(m, copiedText))
    if (!Platform.selectsText()) List(whole)
    else {
      val selected = Platform.selectedText()
      // as the Copy key copies them: clean HTML and prose where they lie in Markdown
      val rich = Clipboard.selection()
      val copy = () => rich match {
        case Some(r) => Clipboard.copyRich(r._1, r._2)
        case None => Clipboard.copy(selected)
      }
      List(Action.worded("menu.copy", ChatWords.copy)(copy).copy(enabled = selected.nonEmpty), whole,
        Action.worded("menu.selectAll", ChatWords.selectAll)(() => list.selectText()))
    }
  }
  private[chat] def authorMenu(m: ChatEntry.Message): List[Action] =
    if (m.self || !AuthorPressed.answers(m.author, onAuthor())) Nil
    else List(Action.worded("menu.author", ChatWords.about(m.author.name), MaterialIcon.Person)(() =>
      pressAuthor(AuthorPressed(m.author, Some(m.id)))))
  // Add reaction, where reactions show (`Transcript.messageActions`' "react"): out of use, saying why, while they
  // cannot be added (`reactionsUnavailable`)
  private[chat] def reactFor(m: ChatEntry.Message): List[Action] =
    if (!reactionsEnabled()) Nil
    else List(MessageAction(MaterialIcon.AddReaction, everyui.emoji.EmojiWords.addReaction,
      () => pickReaction(m, bar.getOrElse(this)), "", Some(() => everyui.emoji.EmojiWords.addReaction),
      reactionsUnavailable()).toAction("react"))

  /** Add reaction on `m` as a menu's entry, for a menu of the app's own (a ⋮ it builds from `actionsFor`): an emoji
    * picker for a reaction, under the buttons beside the message; disabled, the reason as its detail, while reactions
    * cannot be added (`reactionsUnavailable`); None where reactions do not show (`reactionsEnabled` off). */
  def reactionItem(m: ChatEntry.Message): Option[MenuItem] = reactFor(m).headOption.map(_.toMenuItem)

  list.menu.attach { p =>
    val items = menuAt()(p)
    if (items.nonEmpty) {
      if (Platform.remoteNavigation()) Menu.show(items) else Menu.at(p.x, p.y, items)
    }
  }

  // ---- a message's actions ----

  /** What the buttons beside a message offer by default: what `Transcript.messageActions` gives it, by default Copy
    * message ("copy", `MessageAction.copyText`, of `copyText`'s words) where there is a clipboard; nothing elsewhere,
    * and on anything but a message. An app can add Copy as Markdown (`MessageAction.copyMarkdownSource(m,
    * copiedText)`), the same words as they are, there or in `messageActions`. */
  def actionsFor(entry: ChatEntry): List[MessageAction] = entry match {
    case m: ChatEntry.Message => shownBeside(m).filter(_.id != "react").map(MessageAction.from)
    case _ => Nil
  }

  // what its actions offer beside `m`: all but those placed in the menu
  private def shownBeside(m: ChatEntry.Message): List[Action] = entryActions.shown(contextOf(m))
  // `messageActions` as it starts: `actionsFor`
  private lazy val ownActions: ChatEntry => List[MessageAction] = (e: ChatEntry) => actionsFor(e)

  // what the buttons beside `entry` offer: its actions (Add reaction among them where reactions show), or the app's
  // function's and Add reaction after; and the ⋮ where it is asked for and the menu has something
  private def offeredFor(entry: ChatEntry): List[MessageAction] = entry match {
    case m: ChatEntry.Message =>
      val shown = if (messageActions() eq ownActions) {
        // (Add reaction last, after the app's, as it always came)
        val all = shownBeside(m)
        (all.filter(_.id != "react") ++ all.filter(_.id == "react")).map(MessageAction.from)
      }
        else messageActions()(entry) ++ reactFor(m).map(MessageAction.from)
      if (!messageMore()) shown
      else {
        val items = menu()(entry)
        if (items.isEmpty) shown
        else shown :+ MessageAction(MaterialIcon.MoreVert, ChatWords.messageMore, () => bar.foreach { b =>
          val anchor = b.actionButtons.lastOption.getOrElse(b)
          if (Platform.remoteNavigation()) Menu.show(items) else Menu.below(anchor, items)
        }, "", Some(() => ChatWords.messageMore))
      }
    case _ => messageActions()(entry)
  }

  /** An emoji picker under `at` for a reaction to `m`: the one chosen added, or the person's taken away where it is
    * theirs already (`onReact`); none, the reason shown instead, while reactions cannot be added
    * (`reactionsUnavailable`). */
  def pickReaction(m: ChatEntry.Message, at: Component): Unit = reactionsUnavailable() match {
    case Some(why) => Transcript.refuse(why)
    case None => everyui.emoji.EmojiPicker.open(at, emoji =>
      onReact @= Reacted(m.id, emoji, !m.reactions().exists(r => r.mine && r.emoji == emoji)))
  }

  // the message under the pointer, and where the pointer is down the list while it is over it (a scroll under a
  // still pointer brings another under it)
  private val hovered: Var[Option[String]] = own(Var(None))
  private var pointerAt: Option[Double] = None
  private var bar: Option[MessageActions] = None
  // whether the cursor was last moved, or the focus brought here or onto the buttons, by a key (or a tap, where there
  // is no pointer to rest): only then do the buttons stay by the message once the pointer has gone, a click leaving
  // them to the pointer
  private var keyed: Boolean = false
  private def byKey(): Unit = keyed = !Pointer.recent
  // whether the last press was on the buttons: they stay for their message while it lets the focus go (a tap on a
  // button takes none) and while what it does (a menu) has it, until a press lands anywhere else
  private var pressedBar: Boolean = false

  /** The buttons shown beside a message, made the first time there are any to show. */
  def actions: Option[MessageActions] = bar

  private def messageOf(key: String): Option[ChatEntry.Message] = Transcript.message(list.itemAt(list.indexOf(key)))

  private def hoverAt(): Unit = {
    val next = pointerAt.flatMap { y =>
      val down = y - list.absoluteTop + list.offset()
      if (list.count == 0 || down < 0.0 || down >= list.total - list.roomBelow) None
      else Transcript.message(list.itemAt(list.indexAt(down))).map(_.id)
    }
    if (next != hovered()) hovered @= next
  }

  // the pointer off the rows, and off the buttons too a moment later (it goes from one to the other across the gap)
  private def unhover(): Unit = Platform.after(0.15, () =>
    if (pointerAt.isEmpty && !bar.exists(_.event.pointer.over()) && hovered().nonEmpty) hovered @= None)

  /** Which message the buttons are beside: the one the pointer is over; else, where the keys (or a tap) brought the
    * focus, the one they are for while it is on them, or the one under the transcript's cursor while it is on that. */
  private def retarget(): Unit = place(hovered().flatMap(messageOf).orElse {
    if (!keyed && Platform.pointerSupport()) None
    else if (bar.exists(_.holdsFocus)) bar.flatMap(_.message())
    else if (pressedBar) bar.flatMap(_.message())
    else if (list.focused()) Transcript.message(list.currentItem)
    else None
  })

  // the buttons beside `target`, where it is in the list and they offer anything; else put away
  private def place(target: Option[ChatEntry.Message]): Unit = {
    val wanted = target.filter(m => list.indexOf(m.id) >= 0)
    val offered = wanted.map(offeredFor).getOrElse(Nil)
    if (offered.nonEmpty && bar.isEmpty) {
      val made = new MessageActions(list, () => {
        if (bar.exists(_.holdsFocus)) byKey()
        retarget()
      }, () => unhover(),
        // a press on one of them, heard there: they stay for their message as its click lets the focus go and what it
        // does (a menu) takes it, without waiting on the page to hear the press as well, which Android's did not
        () => pressedBar = true)
      // over the rows, under the spinner and "Jump to latest"
      children @= children().flatMap(c => if (c eq list) List(c, made) else List(c))
      list.scrollsFrom(made)
      bar = Some(made)
      follow(window.root.event.pointer.down, (e: everyui.event.PointerEvent) => {
        val on = made.showing() && e.x >= made.absoluteLeft && e.x < made.absoluteLeft + made.size.width() &&
          e.y >= made.absoluteTop && e.y < made.absoluteTop + made.size.height()
        if (on != pressedBar) {
          pressedBar = on
          if (!on) Platform.later(() => retarget())
        }
      })
    }
    bar.foreach(_.show(if (offered.isEmpty) None else wanted, offered))
  }

  private[chat] def rowMoved(row: ChatRow): Unit = bar.foreach(_.rowMoved(row))

  /** The rows shown grouped again (`grouping`): a message's direction changed, which joins it to its neighbours
    * or parts it from them. A row whose entry leads its group as it did keeps its view. */
  private[chat] def regroup(): Unit = list.rows.foreach {
    case r: ChatRow => r.regroup()
    case _ => ()
  }

  // a forward arrow on a message: onto the first stop under it, in the order of what is under it (`under`: by default
  // the words that bring its highlights into view, where they do, then its answers, then the app's actions under it),
  // else the buttons beside it
  private def toActions(entry: ChatEntry): Option[() => Unit] = entry match {
    case m: ChatEntry.Message if firstUnder(m).nonEmpty => firstUnder(m).map(c => () => c.focus())
    case m: ChatEntry.Message if offeredFor(m).nonEmpty => Some(() => {
      keyed = true
      retarget()
      bar.filter(_.showing()).flatMap(_.actionButtons.headOption).foreach(_.focus())
    })
    case _ => None
  }

  // the first stop for the focus under `m`, where it is drawn
  private def firstUnder(m: ChatEntry.Message): Option[Component] = list.rowAt(list.indexOf(m.id)) match {
    case Some(r: ChatRow) => r.message.flatMap(_.firstStop)
    case _ => None
  }

  /** The next highlight of the message `entryId` brought into view, as a press on the words under it brings it, where
    * the message is drawn. */
  private[everyui] def nextHighlight(entryId: String): Unit = list.rowAt(list.indexOf(entryId)) match {
    case Some(r: ChatRow) => r.message.foreach(_.jump())
    case _ => ()
  }

  // on past the last of the app's actions under `m`: onto the buttons beside it, where it has any
  private def toBar(m: ChatEntry.Message): Unit = if (offeredFor(m).nonEmpty) {
    keyed = true
    place(Some(m))
    bar.filter(_.showing()).flatMap(_.actionButtons.headOption).foreach(_.focus())
  }

  // ---- the bottom, and what is earlier ----

  private def furthest: Double = math.max(0.0, list.total - list.size.height())

  /** Scrolled to the newest entry, and kept there. */
  def toLatest(): Unit = {
    pin.pin()
    list.stopFling()
    list.scrollTop(list.total)
    list.current @= (if (list.count > 0) Some(list.keyAt(list.count - 1)) else None)
  }

  // what waits for the earlier entries being fetched to come (`reveal`)
  private var awaiting: List[() => Unit] = Nil

  private def older(): Unit = loadOlder.foreach { fetch =>
    if (!loading() && !exhausted()) {
      loading @= true
      fetch().map { earlier =>
        loading @= false
        // (an earlier page of entries already shown, prepended again, is left out)
        val here = entries().map(_.id).toSet
        val fresh = earlier.filterNot(e => here.contains(e.id))
        if (fresh.isEmpty) exhausted @= true
        else prepend(fresh)
        val waiting = awaiting
        awaiting = Nil
        waiting.foreach(_())
      }.start()
    }
  }

  // each reveal asked for: the latest is the one carried on
  private var revealing = 0

  /** The entry with id `entryId` brought into view at `align` of it (0 its top at the top, the default; 0.5 its middle
    * in the middle) of what the turn header leaves of the view, where that would show over it (`coveredAt`), the
    * cursor put on it, and the transcript let go of the bottom, as a scroll up lets it go ("Jump to latest" shows until
    * it is scrolled back down), unless the bottom is where the entry is: the first unread message
    * under its marker, a search's hit, a link to a message. One not among the entries yet is looked for in earlier
    * ones, asked of `loadOlder` as near the top, until it comes or there are no more. `found` hears whether it was
    * brought into view: false where it is nowhere, or where another reveal was asked for meanwhile, which takes over. */
  def reveal(entryId: String, align: Double = 0.0, found: Boolean => Unit = _ => ()): Unit = {
    revealing += 1
    val ask = revealing
    def seek(): Unit = {
      val i = list.indexOf(entryId)
      if (ask != revealing) found(false)
      else if (i >= 0) {
        pin.letGo()
        // (aligned in what the turn header leaves of the view, where it would show there)
        val (_, covered) = clearOf(c => list.top(i) - c - (list.size.height() - c - list.heightAt(i)) * align)
        list.scrollTo(i, align, covered)
        list.current @= Some(entryId)
        // (where it lies at the bottom, kept there again)
        pin.scrolled(list.offset(), furthest)
        found(true)
      }
      else if (exhausted()) found(false)
      else {
        awaiting = awaiting :+ (() => seek())
        older()
      }
    }
    seek()
  }

  /** `earlier` put before the entries, what shows kept where it is (unless it is kept at the bottom). */
  private def prepend(earlier: Vector[ChatEntry]): Unit = {
    val anchor = if (pin.pinned() || list.count == 0) None else {
      var i = list.indexAt(list.offset())
      while (i < list.count - 1 && Grouping.isDay(list(i))) i += 1
      Some((list.keyAt(i), list.top(i) - list.offset()))
    }
    // the entry that was first keeps its header, though it now continues a group
    entries().headOption.foreach(first => if (!leadsAfter(earlier.lastOption, first)) headed = headed + first.id)
    entries @= earlier ++ entries()
    anchor.foreach { case (key, dy) =>
      val i = list.indexOf(key)
      if (i >= 0) list.scrollTop(list.top(i) - dy)
    }
    // still near the top (a short history): more
    Platform.later(() => nearTop())
  }

  // (scrolled up, from further off, `olderAhead`: a page a second in coming was waited for at the top)
  private def nearTop(): Unit = {
    val screens = if (list.scrollingUp) math.max(1.0, olderAhead()) else 1.0
    if (list.offset() < math.max(Transcript.loadAhead, list.size.height() * screens)) older()
  }

  private def moved(): Unit = {
    // (first, so that a scroll up through room kept under the last entry is still at the bottom)
    list.trimRoom()
    pin.scrolled(list.offset(), furthest)
    nearTop()
    if (pointerAt.nonEmpty) hoverAt()
    findTurn()
  }

  // ---- the turn header ----

  // what `turnHeader` said of each entry asked, by id, with the entry it was asked of (one replaced under the same id
  // is asked again); and the places in the list of those that start a turn, in order
  private var turnOf: Map[String, (ChatEntry, Option[TurnHeader])] = Map.empty
  private var starts: Vector[Int] = Vector.empty
  // the rows `starts` was found in
  private var startsIn: Vector[ChatEntry] = Vector.empty

  private def turnFor(e: ChatEntry, build: ChatEntry => Option[TurnHeader]): Option[TurnHeader] =
    if (Grouping.isDay(e) || Grouping.isWork(e)) None
    else turnOf.get(e.id) match {
      case Some((asked, said)) if asked eq e => said
      case _ =>
        val said = build(e)
        turnOf = turnOf.updated(e.id, (e, said))
        said
    }

  // the turns' starts found again in what the list shows, and what is kept for entries gone let go
  private def restart(): Unit = {
    val all = shown()
    starts = turnHeader() match {
      case None => Vector.empty
      case Some(build) =>
        // (those among the rows that lead as they did kept: an entry added asks only of itself)
        val same = VirtualList.leading(startsIn, all)
        var found = starts.takeWhile(_ < same)
        // (and those they end with, moved on by as many as came in above them: a page of history asks only of itself)
        val ends = VirtualList.trailing(startsIn, all, math.min(startsIn.length, all.length) - same)
        var i = same
        while (i < all.length - ends) {
          if (turnFor(all(i), build).nonEmpty) found = found :+ i
          i += 1
        }
        val by = all.length - startsIn.length
        if (ends == 0) found else found ++ starts.dropWhile(_ < startsIn.length - ends).map(_ + by)
    }
    startsIn = if (turnHeader().isEmpty) Vector.empty else all
    if (turnOf.size > all.length) {
      val here = all.map(_.id).toSet
      turnOf = turnOf.filter { case (id, _) => here.contains(id) }
    }
    findTurn()
  }

  // the turn the topmost row in view belongs to (the last start at or above it), named while its start is out of sight
  // above: its start the topmost row itself, at least in part in view, or no start above it, and there is none
  private def findTurn(): Unit = {
    val next = turnAt(list.offset())
    if (!(next.isEmpty && turnShown().isEmpty) && !next.exists(e => turnShown().exists(_ eq e))) turnShown @= next
    val said = turnShown().flatMap(e => turnOf.get(e.id).flatMap(_._2))
    if (said != header.header()) header.header @= said
    drawTurn(again = false)
  }

  // what `parts.turnHeader` drew for the turn shown, with the entry it was drawn for, where the app's parts draw it
  // otherwise than EveryUI's own (which is `header`, in the transcript's own place for it, as always)
  private var turnDrawn: Option[(ChatEntry, Component)] = None

  // whether the turn header is drawn as EveryUI draws it: its own render and no decorator
  private def ownTurn: Boolean = parts.turnHeader.all.isEmpty && (parts.turnHeader.render() eq Transcript.ownTurnHeader)

  // the turn header drawn for the turn shown by `parts.turnHeader` where the app's parts draw it otherwise than EveryUI
  // does (or again, where they changed), in the header's place; EveryUI's own `header` there otherwise, as always
  private def drawTurn(again: Boolean): Unit = {
    val wanted = if (ownTurn) None else turnShown()
    val same = (turnDrawn, wanted) match {
      case (None, None) => true
      case (Some(d), Some(e)) => d._1 eq e
      case _ => false
    }
    if (again || !same) {
      // what was drawn put away, EveryUI's own header taken out of it first, to be kept
      turnDrawn.foreach { d =>
        if (!(d._2 eq header)) {
          header.parent() match {
            case Some(p: Container) if !(p eq this) => p.children -= header
            case _ => ()
          }
          children -= d._2
          d._2.dispose()
        }
      }
      turnDrawn = wanted.map(e => e -> parts.turnHeader(new MessageCtx(e, true, Some(this),
        () => math.max(0.0, size.width() - transcriptLook.headerSide * 2.0))))
      // in the header's place: what was drawn, else EveryUI's own (at the corner of what holds it, where it is in it)
      val drawn = turnDrawn.map(_._2).getOrElse(header)
      if (!(drawn eq header)) {
        list.scrollsFrom(drawn)
        children -= header
        header.position.left @= 0.0
        header.position.top @= 0.0
      }
      drawn.position.left @= transcriptLook.headerSide
      drawn.position.top @= transcriptLook.headerInset
      // (over the rows and the buttons beside a message, under the spinner and "Jump to latest")
      if (!children().exists(_ eq drawn)) children @= children().flatMap(c => if (c eq spinner) List(drawn, c) else List(c))
    }
  }

  // the turn the header names with the rows scrolled to `offset`: none for no offset (below 0)
  private def turnAt(offset: Double): Option[ChatEntry] =
    turnHeader() match {
      case Some(build) if starts.nonEmpty && list.count > 0 && offset >= 0.0 =>
        val top = list.indexAt(math.max(0.0, math.min(furthest, offset)))
        // the last start at or above it
        var low = 0
        var high = starts.length - 1
        var at = -1
        while (low <= high) {
          val mid = (low + high) / 2
          if (starts(mid) <= top) {
            at = mid
            low = mid + 1
          }
          else high = mid - 1
        }
        if (at < 0 || starts(at) >= top || starts(at) >= list.count) None
        else Some(list(starts(at))).filter(e => turnFor(e, build).nonEmpty)
      case _ => None
    }

  /** The transcript taken to `entry`, the start of a turn, as a press on the turn header takes it: its top at the top,
    * the cursor on it (`reveal`), gliding there where it is within two views and motion is not asked to be less
    * (`everyui.motion.ReduceMotion`, `everyui.perf.Quality.glides`), else at once. */
  def toTurn(entry: ChatEntry): Unit = {
    val i = list.indexOf(entry.id)
    // the focus on the header, which hides as the entry comes into view, goes to the rows
    if (header.focused()) list.focus()
    stopTurnGlide()
    if (i < 0) reveal(entry.id)
    else {
      val from = list.offset()
      val to = math.max(0.0, math.min(furthest, list.top(i)))
      val near = math.abs(to - from) <= list.size.height() * 2.0
      if (!near || math.abs(to - from) < 1.0 || !everyui.perf.Quality.glides || everyui.motion.ReduceMotion())
        reveal(entry.id)
      else {
        pin.letGo()
        list.stopFling()
        import everyui.task.*
        import scala.concurrent.duration.*
        val move = PartialAnimate(() => list.offset(), (d: Double) => list.scrollTop(d), () => {
          val now = list.indexOf(entry.id)
          if (now < 0) list.offset() else math.max(0.0, math.min(furthest, list.top(now)))
        }).in(Transcript.turnGlide.millis).easing(everyui.easing.Easing.cubicOut)
        val run = sequential(move, synchronous {
          turnGlideRun = None
          reveal(entry.id)
        }).start()
        // (where the app runs no frame loop nothing would step it: there at once)
        if (!everyui.task.Frames.running) {
          run.cancel()
          reveal(entry.id)
        }
        else {
          turnGlideRun = Some(run)
          // and there by then whatever happens, the loop held up or not
          Platform.after(Transcript.turnGlide.toDouble / 1000.0 + 0.4, () => if (turnGlideRun.exists(_ eq run)) {
            stopTurnGlide()
            reveal(entry.id)
          })
        }
      }
    }
  }

  // the glide to a turn's start under way
  private var turnGlideRun: Option[everyui.task.TaskInstance] = None

  private def stopTurnGlide(): Unit = {
    turnGlideRun.foreach(_.cancel())
    turnGlideRun = None
  }

  // ---- keys ----

  private def indexOfCurrent: Int = list.current().map(list.indexOf).getOrElse(-1)

  // whether row `i` shows, at least in part
  private def inView(i: Int): Boolean = i >= 0 && i < list.count && list.top(i) + list.heightAt(i) > list.offset() &&
    list.top(i) < list.offset() + list.size.height()

  private def cursorTo(i: Int): Unit = if (i >= 0 && i < list.count) list.current @= Some(list.keyAt(i))

  // row `i` brought into view: its top where it is taller than the view and it is gone down to, else all of it
  private def bring(i: Int, down: Boolean): Unit = {
    val h = list.size.height()
    if (list.heightAt(i) > h) list.scrollTop(if (down) list.top(i) else list.top(i) + list.heightAt(i) - h)
    else {
      list.reveal(i)
      // (its top clear of the turn header, where that would show over it)
      if (list.top(i) < list.offset() + coveredAt(list.offset())) list.scrollTop(clearOf(c => list.top(i) - c)._1)
    }
  }

  private def step(down: Boolean): Unit = if (list.count > 0) {
    val h = list.size.height()
    val at = indexOfCurrent
    if (!inView(at)) {
      // the cursor was elsewhere: it starts from what shows
      val first = list.indexAt(list.offset())
      val last = list.indexAt(list.offset() + h - 1.0)
      cursorTo(if (down) first else last)
    } else if (down) {
      val bottom = list.top(at) + list.heightAt(at)
      if (bottom > list.offset() + h + 1.0) list.scrollBy(math.min(Transcript.lineStep, bottom - list.offset() - h))
      else if (at + 1 < list.count) {
        cursorTo(at + 1)
        bring(at + 1, down = true)
      } else list.scrollTop(list.total)
    } else {
      val top = list.top(at)
      // (what the turn header hides of it is not yet shown)
      val covered = coveredAt(list.offset())
      if (top < list.offset() + covered - 1.0)
        list.scrollBy(-math.min(Transcript.lineStep, list.offset() + covered - top))
      else if (at > 0) {
        cursorTo(at - 1)
        bring(at - 1, down = false)
      }
    }
  }

  private def page(down: Boolean): Unit = {
    val h = list.size.height()
    list.scrollBy(if (down) h - Transcript.lineStep else Transcript.lineStep - h)
    cursorTo(if (down) list.indexAt(list.offset() + h - 1.0) else list.indexAt(list.offset()))
  }

  /** Enter on an entry: a tool call or reasoning opened or closed, the app's component gone into. */
  private def act(entry: ChatEntry): Option[() => Unit] = entry match {
    case w: ChatEntry.Marker if Grouping.isWork(w) => workView(w).flatMap(v => Focus.candidates(v).headOption)
      .map(c => () => c.focus())
    case a: ChatEntry.Activity if a.opens => Some(() => a.expanded @= !a.expanded())
    case t: ChatEntry.Thinking => Some(() => t.expanded @= !t.expanded())
    case c: ChatEntry.Custom => Some(() => Focus.candidates(made(c)).headOption.foreach(_.focus()))
    case _ => None
  }

  // the view drawn for somebody at work, where its row is drawn
  private def workView(w: ChatEntry): Option[WorkingView] =
    list.rowAt(list.indexOf(w.id)).flatMap {
      case r: ChatRow => r.shown match {
        case Some(v: WorkingView) => Some(v)
        case _ => None
      }
      case _ => None
    }

  private def open(entry: ChatEntry, on: Boolean): Option[() => Unit] = entry match {
    case w: ChatEntry.Marker if Grouping.isWork(w) => slotOf(w).filter(s => s.expanded() != on &&
      (s.expanded() || workView(w).exists(_.words.elided()))).map(s => () => s.expanded @= on)
    case a: ChatEntry.Activity if a.opens && a.expanded() != on => Some(() => a.expanded @= on)
    case t: ChatEntry.Thinking if t.expanded() != on => Some(() => t.expanded @= on)
    case _ => None
  }

  list.host = this
  list.keysOfKind(Transcript.keys)
  /** This transcript's keys (`Transcript.keys`, under them a list's), to rebind, unbind or add to here alone: its
    * list's. */
  def keys: ListKeys = list.keys

  // the entry under the cursor, where it is in view, for a command on it
  private def keyEntry: Option[ChatEntry] = if (inView(indexOfCurrent)) list.currentItem else None
  // (an arrow on out at either end leaves the transcript, as the focus layer says)
  private[chat] def keyStep(down: Boolean): Option[() => Unit] = if (list.count == 0) None else {
    val at = indexOfCurrent
    val atEnd = at == list.count - 1 && list.offset() >= furthest - 1.0
    val atStart = at == 0 && list.offset() <= 0.0
    if (if (down) atEnd else atStart) None else Some(() => step(down))
  }
  private[chat] def keyPage(down: Boolean): Option[() => Unit] = if (list.count == 0) None else Some(() => page(down))
  private[chat] def keyEnd(latest: Boolean): Option[() => Unit] =
    if (list.count == 0) None
    else if (latest) Some(() => toLatest())
    else Some(() => {
      list.scrollTop(0.0)
      cursorTo(0)
    })
  private[chat] def keyAct: Option[() => Unit] = if (list.count == 0) None else keyEntry.flatMap(act)
  private[chat] def keyOpen(on: Boolean): Option[() => Unit] =
    if (list.count == 0) None
    else keyEntry.flatMap(e => if (on) open(e, on = true).orElse(toActions(e)) else open(e, on = false))
  private[chat] def keyCopy(all: Boolean): Option[() => Unit] =
    if (list.count == 0) None
    else if (all) (if (Platform.selectsText()) Some(() => list.selectText()) else None)
    else if (!Clipboard.copies || Platform.selectedText().nonEmpty) None
    else list.currentItem match {
      case Some(m: ChatEntry.Message) => Some(() => MessageAction.copy(m, copiedText))
      case _ => None
    }
  // a click opens what it lands on itself (a tool call's line) and puts the cursor on its entry where it is, leaving the
  // scroll be (and the words a drag it ended selected)
  list.clicks = (i: Int, _: Double) => {
    cursorTo(i)
    true
  }

  /** Whether something in an entry has the keyboard: a field the app put in it, being typed into. */
  val typing: Val[Boolean] = own(Val(Focus.focused().exists(f => f.takesTyping && Focus.within(f, list))))
  // whether the transcript was kept at the bottom when typing in an entry began, to be again once it ends
  private var pinnedForTyping = false

  // the field typed into in an entry, with `Transcript.typingMargin` about it, scrolled into what the view shows
  private def keepTyping(): Unit = Focus.focused().filter(_.takesTyping).foreach { f =>
    var row: Option[Component] = Some(f)
    while (row.exists(r => !r.parent().exists(_ eq list))) row = row.flatMap(_.parent())
    row.foreach {
      case r: ListRow[?] @unchecked if r.index() >= 0 =>
        val top = list.top(r.index()) + (f.absoluteTop - r.absoluteTop) - list.offset()
        val bottom = top + f.size.height()
        val margin = transcriptLook.typingMargin
        val room = list.size.height() - margin
        if (bottom > room) list.scrollTop(list.offset() + bottom - room)
        else if (top < margin) list.scrollTop(list.offset() - (margin - top))
      case _ => ()
    }
  }

  // ---- following ----

  follow(entries, (_: Vector[ChatEntry]) => reshow())
  follow(working, (_: Vector[Working]) => atWork())
  roomStays.attach(on => if (!on) list.letRoomGo())
  // the turns' starts found again as the rows change (heard after the list has its rows), and as the app says otherwise
  shown.attach(_ => restart(), Priority.Low)
  turnHeader.attach { _ =>
    turnOf = Map.empty
    startsIn = Vector.empty
    restart()
  }
  // (rows drawn at another width are as tall as they now draw: the topmost may be another)
  list.size.width.attach(_ => Platform.later(() => findTurn()), Priority.Low)
  dayMarkers.attach { _ =>
    reshowAll(entries())
    list.redecorateAll()
  }
  // (heard before the list lays its rows out for the move, which can draw some at new heights: whether the move
  // reached the bottom is judged against the rows it was made against)
  list.offset.attach(_ => moved(), Priority.Low)
  // kept at the bottom as rows arrive and grow, and as the view changes size, while it is pinned, and while nothing in
  // an entry is being typed into: a field there (a sign-in card's) stays where it is as entries arrive under it, which
  // the jump to the newest counts, and is kept in sight as the view grows shorter (the keyboard coming up)
  list.followsEnd := pin.pinned() && !typing()
  typing.attach { on =>
    if (on) {
      pinnedForTyping = pin.pinned()
      pin.letGo()
    }
    else if (pinnedForTyping) {
      pinnedForTyping = false
      pin.pin()
      list.scrollTop(list.total)
    }
  }
  list.size.height.attach(_ => if (typing()) keepTyping(), Priority.Low)
  // a message's buttons follow the pointer where there is one to rest, and the cursor while the transcript has the focus
  if (Platform.pointerSupport()) {
    list.event.pointer.move.attach { e =>
      pointerAt = Some(e.y)
      hoverAt()
    }
    list.event.pointer.leave.attach { _ =>
      pointerAt = None
      unhover()
    }
  }
  hovered.attach(_ => retarget())
  list.focused.attach { on =>
    if (on) byKey()
    retarget()
  }
  list.current.attach { _ =>
    byKey()
    retarget()
  }
  shown.attach(_ => retarget())
  messageActions.attach(_ => retarget())
  follow(entryActions.providers, (_: List[ActionProvider[MessageCtx]]) => retarget())
  follow(messageMore, (_: Boolean) => retarget())
  reactionsEnabled.attach(_ => retarget())
  reactionsUnavailable.attach(_ => retarget())
  // its rows drawn again as what draws them changes: its parts, the app's decorators, what is over and under a
  // bubble, and how a bubble is drawn (each heard only as it changes)
  private val redrawn: Any => Unit = _ => list.rows.foreach {
    case r: ChatRow => r.remake()
    case _ => ()
  }
  List(parts.message, parts.activity, parts.thinking, parts.marker, parts.working, parts.custom,
    parts.gutter).foreach { p =>
    follow(p.render, redrawn)
    follow(p.decorators, redrawn)
  }
  List(Transcript.parts.message, Transcript.parts.activity, Transcript.parts.thinking, Transcript.parts.marker,
    Transcript.parts.working, Transcript.parts.custom, Transcript.parts.gutter).foreach(p => follow(p.decorators, redrawn))
  follow(over.items, redrawn)
  follow(under.items, redrawn)
  follow(bubbleTone, redrawn)
  follow(footTimes, redrawn)
  follow(markPlace, redrawn)
  follow(markerTimes, redrawn)
  // a message's pieces, the app's and this one's, as they change (each part heard alone: one changed remakes the rows
  // in view, nothing else)
  private def followPiece[C](own: Part[C], app: Part[C]): Unit = {
    follow(own.render, redrawn)
    follow(own.decorators, redrawn)
    follow(app.decorators, redrawn)
  }
  followPiece(messageParts.face, MessageView.parts.face)
  followPiece(messageParts.header, MessageView.parts.header)
  followPiece(messageParts.words, MessageView.parts.words)
  followPiece(messageParts.bubble, MessageView.parts.bubble)
  followPiece(messageParts.foot, MessageView.parts.foot)
  followPiece(parts.day, Transcript.parts.day)
  // another conversation's look: the heights of rows out of view forgotten and guessed again under it (its `estimate`),
  // the top row in view kept where it is (or the newest at the bottom, pinned there), and the rows in view made again
  private val switched: Any => Unit = _ => {
    list.forgetHeights()
    redrawn(())
    if (pin.pinned()) list.scrollTop(list.total)
  }
  follow(conversationLook, switched)
  // and grouped again as the rule changes, or its gap: each row asked whether it leads, drawn again where that changed
  private val regrouped: Any => Unit = _ => regroup()
  follow(grouping, regrouped)
  follow(groupGap, regrouped)
  private val turnRedrawn: Any => Unit = _ => drawTurn(again = true)
  follow(parts.turnHeader.render, turnRedrawn)
  follow(parts.turnHeader.decorators, turnRedrawn)
  follow(Transcript.parts.turnHeader.decorators, turnRedrawn)
  onDispose(() => {
    screen.stop()
    stopTurnGlide()
    wake(0) = None
    kept.values.foreach(_.dispose())
    kept = Map.empty
    // its day markers' words, bound to the language and the ticker: unbound, or the language (which lives on) held
    // every transcript ever made, and through it the whole view it was in
    days.values.foreach(m => Component.unbind(m.text))
    days = Map.empty
    hidden = Map.empty
    scrolls = Map.empty
  })
  evictAfter.attach(_ => sweep())
  reshowAll(entries())
  // (made off the screen, as every transcript is: shown in this turn, it keeps its rows; never shown, they go)
  if (!screen()) away()
  list.scrollTop(list.total)
  Platform.later(() => nearTop())

  override def focus(): Unit = list.focus()
  override def kind: String = "Transcript"
}

object Transcript {
  // whether each of `added` has an id of its own: none of `here`, nor another of them
  private def fresh(added: Vector[ChatEntry], here: Set[String]): Boolean = {
    var seen: Set[String] = Set.empty
    var ok = true
    var i = 0
    while (ok && i < added.length) {
      val id = added(i).id
      ok = !here.contains(id) && !seen.contains(id)
      if (added.length > 1) seen = seen + id
      i += 1
    }
    ok
  }

  // the transcript a list's command acts on
  private def transcript(c: VirtualList.KeyCtx): Option[Transcript] = c.host match {
    case t: Transcript => Some(t)
    case _ => None
  }

  /** Every transcript's keys (`everyui.seam.Keys`), over a list's (`VirtualList.keys`): Up and Down step through the
    * entries ("transcript.up", "transcript.down"), leaving at either end; Page Up and Down page ("transcript.pageUp",
    * "transcript.pageDown"); End goes to the latest ("transcript.latest") and Home to the first ("transcript.first");
    * Enter or Space acts on the entry under the cursor ("transcript.activate"); the arrow the words run towards opens
    * it or goes to its actions ("transcript.open"), the other closes it ("transcript.close"); the primary modifier with
    * C copies the message under the cursor where no words are selected ("transcript.copy"), and with A selects every
    * word ("transcript.selectAll"). */
  val keys: Keys[VirtualList.KeyCtx] = {
    val k = VirtualList.keys.derive()
    def on(id: String, word: String, chords: String*)(f: Transcript => Option[() => Unit]) =
      VirtualList.command(id, word, chords*)(c => transcript(c).flatMap(f))
    k.commands @= List(
      on("transcript.copy", "keys.copy", "Primary+C")(_.keyCopy(all = false)),
      on("transcript.selectAll", "selectAll", "Primary+A")(_.keyCopy(all = true)),
      on("transcript.down", "keys.down", "ArrowDown")(_.keyStep(down = true)),
      on("transcript.up", "keys.up", "ArrowUp")(_.keyStep(down = false)),
      on("transcript.pageDown", "keys.pageDown", "PageDown", "Shift+PageDown")(_.keyPage(down = true)),
      on("transcript.pageUp", "keys.pageUp", "PageUp", "Shift+PageUp")(_.keyPage(down = false)),
      on("transcript.latest", "keys.last", "End", "Shift+End")(_.keyEnd(latest = true)),
      on("transcript.first", "keys.first", "Home", "Shift+Home")(_.keyEnd(latest = false)),
      on("transcript.activate", "keys.activate", "Enter", "Shift+Enter", "Space", "Shift+Space")(_.keyAct),
      on("transcript.open", "keys.expand", "Onward", "Shift+Onward")(_.keyOpen(on = true)),
      on("transcript.close", "keys.collapse", "Backward", "Shift+Backward")(_.keyOpen(on = false)))
    k
  }

  /** How long what the transcript keeps for an entry may be out of sight before it is let go, unless the app says
    * otherwise (`evictAfter`). */
  val evictDefault: FiniteDuration = 2.minutes

  /** EveryUI's own drawing of a message, a tool call and the turn header (`parts`' default `render`s). */
  val ownMessage: MessageCtx => Component = ctx => ctx.transcript.get.messageView(ctx)
  val ownActivity: MessageCtx => Component = ctx => ctx.transcript.get.activityView(ctx)
  val ownTurnHeader: MessageCtx => Component = ctx => ctx.transcript.get.header
  val ownThinking: MessageCtx => Component = ctx => ctx.entry match {
    case t: ChatEntry.Thinking => ctx.transcript.get.thinkingView(t, ctx.row.get)
    case _ => new Container
  }
  val ownMarker: MessageCtx => Component = ctx => ctx.entry match {
    case m: ChatEntry.Marker => ctx.transcript.get.markerView(m, ctx.row.get)
    case _ => new Container
  }
  val ownWorking: MessageCtx => Component = ctx => ctx.entry match {
    case m: ChatEntry.Marker => ctx.transcript.get.workingView(m, ctx.row.get)
    case _ => new Container
  }
  val ownCustom: MessageCtx => Component = ctx => ctx.entry match {
    case c: ChatEntry.Custom => ctx.transcript.get.customView(c, ctx.row.get)
    case _ => new Container
  }
  /** What the room before a row holds by default: nothing (never asked, while the app draws nothing there). */
  val noGutter: MessageCtx => Component = _ => new Container
  /** EveryUI's separator naming a day (`parts.day`'s default `render`): a note, as `parts.marker` draws it. */
  val ownDay: DayCtx => Component = c => c.transcript.dayView(c)

  /** EveryUI's own decorators of a message: "rail", the entry's rail (`ChatEntry.rail`) drawn down the row's start edge
    * the row's whole height, and "highlights", its highlighted passages (`ChatEntry.Message.highlights`) marked in its
    * words and counted under the bubble. Taken away (`parts.message.remove("rail")`), a message has none of it; given
    * another under the same id, the app's draws it in its place. */
  val railed: Decorator[MessageCtx] = Decorator("rail", (ctx: MessageCtx, drawn: Component) => {
    ctx.railed = true
    drawn
  })
  val highlighted: Decorator[MessageCtx] = Decorator("highlights", (ctx: MessageCtx, drawn: Component) => {
    ctx.view.foreach(_.highlight())
    drawn
  })

  /** What every transcript draws for its messages (`message`: EveryUI's `MessageView`, decorated with "rail" and
    * "highlights"), its tool calls (`activity`: `ActivityView`) and its turn header (`turnHeader`: `TurnHeaderView`,
    * handed the entry that starts the turn), each handed the entry (`MessageCtx`), so a look of the app's reads its own
    * data from the entry and needs no new field. A transcript's own (`parts`) follows these until it is given its own.
    * A message's part drawn otherwise than EveryUI's (`render`) has none of what EveryUI's view does (its buttons'
    * place, its answers, its keys); decorated, it keeps them all.
    * {{{
    *   Transcript.parts.message.decorate("badge") { (ctx, drawn) => Badged(drawn, ctx.entry.id) }
    *   Transcript.parts.turnHeader.render @= (ctx => MyHeader(ctx.entry, () => ctx.transcript.foreach(_.toTurn(ctx.entry))))
    * }}} */
  val parts: TranscriptParts = new TranscriptParts(new Part(ownMessage, List(railed, highlighted)),
    new Part(ownActivity), new Part(ownTurnHeader))

  /** How every transcript draws a message's bubble as it stands (`BubbleTone`, a transcript's own `bubbleTone` following
    * it): EveryUI's own (`MessageView.toneOf`) edges and washes one that asks something of the person in the warning
    * tone, and one sent or come from elsewhere in its direction's tone. An app's function reads its own data from the
    * message and gives the tone, or EveryUI's (`MessageView.toneOf(m)`) where it has nothing to say.
    * {{{
    *   Transcript.bubbleTone @= (m => if (pinned(m.id)) BubbleTone(Theme.accent().withAlpha(0.3)) else MessageView.toneOf(m))
    * }}} */
  val bubbleTone: Policy[ChatEntry.Message => BubbleTone] = new Policy(MessageView.toneOf)

  /** The conversation's look every transcript draws its messages in (`ConversationLook`, a transcript's own
    * `conversationLook` following it): EveryUI's own bubbles (`looks.bubbles`), the transcript as it always was, until
    * the app picks another, or changes one.
    * {{{
    *   Transcript.conversationLook @= Transcript.looks.plainRows
    * }}} */
  val conversationLook: Policy[ConversationLook] = new Policy(looks.bubbles)

  /** The conversation's looks EveryUI has ready (`ConversationLook`), each picked in a line and changed as any case
    * class is (`copy`): `bubbles`, `plainRows` and `compact`. */
  object looks {
    /** Bubbles: everybody else's at the start edge under their face and name, the person's own at the end edge, each on
      * a rounded fill in its tone, a grouped message's time at its foot. EveryUI's own: the transcript as it always
      * was. */
    val bubbles: ConversationLook = ConversationLook(MessageLayout.bubbles, ownAtEnd = true,
      face = c => MessagePieces.face(c), header = c => MessagePieces.header(c), bubble = b => MessagePieces.bubble(b),
      foot = c => MessagePieces.foot(c))

    /** Plain rows: every message at the start edge, the person's own too, with its face and its header (name and time)
      * over its words on nothing, the rest of a group under them; no time at a grouped message's foot. A little more
      * room above a group, none inside a bubble. Tool calls, reasoning and the app's cards line up with the words, past
      * the faces' room, as they do in bubbles. */
    val plainRows: ConversationLook = ConversationLook(MessageLayout.rows, ownAtEnd = false,
      face = c => MessagePieces.face(c), header = c => MessagePieces.header(c),
      bubble = b => MessagePieces.bare(b.content), foot = _ => MessagePieces.none,
      room = r => r.copy(groupGap = Theme.density().of(12.0), lineGap = Theme.density().of(2.0), padX = 0.0,
        padY = Theme.density().of(1.0)),
      estimate = (e, width) => estimateRows(e, width))

    /** Compact: one line a message where it fits, its time of day and its author's name at the start of the words'
      * line (`MessageLayout.inline`), no faces, little room between them; on a phone (`MessageLayout.inlineNarrow`) the
      * time and name over the words. Tool calls, reasoning and the app's cards at the side margin with the words, and
      * somebody at work too, their face small at the start of their name's line, where a face put in a message goes;
      * the notes and the day's separator closer to their neighbours. */
    val compact: ConversationLook = plainRows.copy(layout = MessageLayout.inline,
      face = _ => MessagePieces.none,
      header = c => compactHeader(c),
      room = r => r.copy(groupGap = Theme.density().of(4.0), lineGap = 0.0, padX = 0.0, padY = Theme.density().of(1.0)),
      estimate = (e, width) => estimateCompact(e, width),
      rows = RowPlaces(activity = RowPlace.atSide(), thinking = RowPlace.atSide(), custom = RowPlace.atSide(),
        marker = RowPlace(above = -compactTrim, below = -compactTrim), day = RowPlace(above = -compactTrim,
          below = -compactTrim), working = RowPlace.atSide(above = -compactTrim).copy(faceInLine = true)))

    // compact's header: the time of day, then the name
    private def compactHeader(c: PieceCtx): Component = {
      val row = Row(Theme.density().of(6.0), middle = true)()
      val time = MessagePieces.time(c, absolute = true)
      row.children ++= List(time, MessagePieces.name(c))
      c.markAfter(row, time)
      row
    }
  }

  // how much nearer a note and a day's separator are to their neighbours in a compact transcript, either side, and
  // somebody at work to what is over them (the room over a row less this is what is over a compact message)
  private def compactTrim: Double = 6.0

  /** How long what every transcript makes for an entry lives (`EntryLifecycle`, a transcript's own `entryLifecycle`
    * following it): let go once out of sight for `evictAfter`, made once per id, by default. */
  val entryLifecycle: Policy[EntryLifecycle] = new Policy(EntryLifecycle.default)

  object defaults {
    /** The room every transcript lays its rows out with (`TranscriptLook`), and every row in it: EveryUI's own under
      * the app's tokens, followed as they change, until the app gives its own. */
    val look: Policy[TranscriptLook] = new Policy(TranscriptLook.fromTokens)
    /** How long after the message before it a message by the same author leads a group again in every transcript
      * (a transcript's own `groupGap` follows it): 5 minutes; None never parts a run by time. */
    val groupGap: Policy[Option[FiniteDuration]] = new Policy[Option[FiniteDuration]](Some(5.minutes))
    /** Which entries lead a group in every transcript (a transcript's own `grouping` follows it), handed the entry
      * before and the entry: EveryUI's (`Grouping.standard`), by author, direction and the transcript's `groupGap`.
      * {{{
      *   Transcript.defaults.grouping @= ((before, entry) => Grouping.leads(before, entry) || pinned(entry.id))
      * }}} */
    val grouping: Policy[(Option[ChatEntry], ChatEntry) => Boolean] =
      new Policy[(Option[ChatEntry], ChatEntry) => Boolean](Grouping.standard)
    /** Whether a message in a group, not its first, shows its own time at its bubble's foot in every transcript (a
      * transcript's own `footTimes` follows it): on. */
    val footTimes: Policy[Boolean] = new Policy[Boolean](true)
    /** Where a message's mark stands in every transcript (a transcript's own `markPlace` follows it): after its time. */
    val markPlace: Policy[MarkPlace] = new Policy[MarkPlace](MarkPlace.Beside)
    /** Whether a note with a time shows it after its words in every transcript (a transcript's own `markerTimes`
      * follows it): on. */
    val markerTimes: Policy[Boolean] = new Policy[Boolean](true)
    /** Whether the room of a row at work that goes is kept under the last entry, handed that entry, in every transcript
      * (a transcript's own `keepsWorkingRoom` follows it): never. */
    val keepsWorkingRoom: Policy[ChatEntry => Boolean] = new Policy[ChatEntry => Boolean]((_: ChatEntry) => false)
  }

  /** A press on a reaction's control refused while reactions cannot be added (`Transcript.reactionsUnavailable`): the
    * reason shown as a short notice (`Toast`, which a screen reader reads out), where there is one. */
  private[chat] def refuse(why: String): Unit = if (why.nonEmpty) everyui.kit.Toast.show(why)

  /** Whether `p` gives a message's context menu and ⋮ (its id starts "menu."), rather than the buttons beside it, for
    * its actions that do not say where they go (`Placement.Default`). */
  def inMenu(p: ActionProvider[MessageCtx]): Boolean = Actions.inMenu(p.id)

  // Add reaction, where reactions show; and the context menu's Copy, Copy message and Select all, and About the author
  private val react: MessageCtx => List[Action] = ctx => ctx.message.flatMap(m => ctx.transcript.map(_.reactFor(m)))
    .getOrElse(Nil)
  private val menuCopy: MessageCtx => List[Action] = ctx => ctx.message.flatMap(m => ctx.transcript.map(_.copyMenu(m)))
    .getOrElse(Nil)
  private val menuAuthor: MessageCtx => List[Action] = ctx =>
    ctx.message.flatMap(m => ctx.transcript.map(_.authorMenu(m))).getOrElse(Nil)

  // Copy message, where there is a clipboard
  private val copy: MessageCtx => List[Action] = ctx => ctx.message match {
    case Some(m) if Clipboard.copies => List(MessageAction.copyText(m, ctx.copied).toAction("copy"))
    case _ => Nil
  }

  /** What the small row of buttons beside a message offers in every transcript (`MessageActions`), where the
    * transcript's `messageActions` is not given a function of its own: providers in order, each handed the message
    * (`MessageCtx`), one list for the buttons beside a message (`Placement.Hover` its `natural`), and its context menu
    * and its ⋮ (those placed in the menu: an action that says `Placement.Menu`, and by default the providers' whose
    * ids start "menu."; a rule between one provider's and the next's). EveryUI's own are "copy", Copy message beside it
    * where there is a clipboard (`MessageAction.copyText`, of the transcript's `copyText`'s words); "react", Add
    * reaction where reactions show (last beside it, after the app's); and in its menu "menu.copy" (Copy the words
    * selected, Copy message, Select all) and "menu.author" (About the author). A transcript's own (`entryActions`)
    * follows these.
    * {{{
    *   Transcript.messageActions.add(ActionProvider("quote", ctx => ctx.message.toList.map(m =>
    *     Action.now("quote", "Quote", MaterialIcon.FormatQuote)(() => composer.insert("> " + m.text())))))
    * }}} */
  val messageActions: Actions[MessageCtx] = new Actions(List(ActionProvider("copy", copy), ActionProvider("react", react),
    ActionProvider("menu.copy", menuCopy), ActionProvider("menu.author", menuAuthor)), Placement.Hover)

  /** Whether the buttons beside a message end with a ⋮ holding its context menu (`Transcript.messageMore` on each): off.
    */
  val messageMore: Policy[Boolean] = new Policy(false)
  /** How much room a field typed into in an entry is kept from the view's edge (`typing`). */
  val typingMargin: Double = 16.0
  /** A row's height before it has drawn itself. */
  val guess: Double = 64.0
  /** About how tall a row for somebody at work (`working`) draws, with a line of what they are doing. */
  val workGuess: Double = 68.0
  /** Space at either side of the rows. */
  val side: Double = 12.0
  /** An avatar's size, and the room it and the gap after it take before everybody else's bubbles. */
  val avatar: Double = 32.0
  val lead: Double = 40.0
  /** An avatar's size on a phone (`narrow`), where it sits small at the start of the name's line, the bubble under
    * both, and the gap between it and the name. */
  val smallAvatar: Double = 20.0
  val smallGap: Double = 6.0
  /** Space inside a bubble: across and down. */
  val padX: Double = 12.0
  val padY: Double = 8.0
  /** Space above a group, and between the messages in one. */
  val groupGap: Double = 10.0
  val lineGap: Double = 2.0
  /** An entry's rail (`ChatEntry.rail`): how wide, how far in from the start edge, and the room kept for it before the
    * rows where the transcript keeps some (`rails`). */
  val railWidth: Double = 3.0
  val railInset: Double = 4.0
  val railGutter: Double = 6.0
  /** How far an arrow scrolls through an entry taller than the view. */
  val lineStep: Double = 48.0
  /** How near the top earlier entries are asked for. */
  val loadAhead: Double = 600.0
  /** The room a revealed passage keeps from the turn header, the view's edges and "Jump to latest". */
  val revealRoom: Double = 16.0
  /** How often, in seconds, a row's name to a screen reader takes up a message's words while they stream in: each word
    * read the whole message out as Markdown again, and wrote the platform a new name, a token costing the message.
    * Once it has streamed in, its name has all of it at once. */
  val nameEvery: Double = 1.0
  /** How long a press on the turn header glides to the turn's start, in milliseconds. */
  val turnGlide: Long = 250L
  /** Below this width, a phone's: everything in the flow takes all of it but the side margins, the avatar goes small
    * beside the name, and no room is kept for the rails. */
  val narrow: Double = 600.0

  /** Where everybody else's bubbles, tool calls, reasoning and the app's components start along a row `width` wide:
    * past the avatar's room, or on a phone (`narrow`) just inside the side margin. */
  def indent(width: Double): Double = if (width < narrow) side else side + lead

  /** The widest a bubble may be in a transcript `width` wide: three quarters of it, or on a phone all but the side
    * margins. */
  def widest(width: Double): Double =
    if (width < narrow) math.max(80.0, width - side * 2.0) else width * 0.75

  /** The room kept before the rows for the rails in a transcript `width` wide that keeps some (`rails`): none where
    * the rows would then be a phone's, the rails drawing in the side margin. */
  def gutter(width: Double, rails: Boolean): Double =
    if (rails && width - railGutter >= narrow) railGutter else 0.0

  // a leading message's header (its name and time, and on a phone the small avatar), near enough
  private def headerGuess(width: Double): Double = if (width < narrow) smallAvatar + 4.0 else 22.0

  /** About how tall `entry` draws in a transcript `width` wide, before it has (`VirtualList.estimate`): from the length
    * of its lines, its code, tables and pictures, rounded up rather than down, so that a transcript opened at its newest
    * makes about the rows that show rather than a dozen more it then puts away. */
  def estimate(entry: ChatEntry, width: Double, bodyLines: Int): Double = entry match {
    case m: ChatEntry.Message => groupGap + headerGuess(width) + padY * 2.0 +
      estimateText(m.text(), widest(width) - padX * 2.0) + (if (m.meta().nonEmpty || m.streaming()) 18.0 else 0.0) +
      (if (m.directionNow.nonEmpty) 20.0 else 0.0) + QuickReplies.estimate(m.repliesNow)
    case a: ChatEntry.Activity => 48.0 + (if (a.body().isEmpty) 0.0
      else math.min(estimateText(a.body(), widest(width) - padX * 2.0 - 40.0), 20.0 * math.max(1, bodyLines)))
    case _: ChatEntry.Thinking => 44.0
    case _: ChatEntry.Marker => 42.0
    case _: ChatEntry.Custom => guess
  }

  /** About how tall `entry` draws in plain rows (`looks.plainRows`) in a transcript `width` wide: a message as a group's
    * first, its header over its words on nothing, as wide as a bubble may be (`widest`); None for the rest, guessed as in
    * bubbles. */
  def estimateRows(entry: ChatEntry, width: Double): Option[Double] = entry match {
    case m: ChatEntry.Message =>
      val across = widest(width)
      Some(12.0 + headerGuess(width) + 2.0 + estimateText(m.text(), across) + messageExtras(m))
    case _ => None
  }

  /** About how tall `entry` draws in a compact transcript (`looks.compact`) `width` wide: a message's words after its
    * time and name (over them on a phone, `MessageLayout.inlineNarrow`); a note and a day's separator a little closer
    * to their neighbours; None for the rest, guessed as in bubbles. */
  def estimateCompact(entry: ChatEntry, width: Double): Option[Double] = entry match {
    case m: ChatEntry.Message =>
      val stacked = width < MessageLayout.inlineNarrow
      val across = math.max(80.0, width - side * 2.0 - (if (stacked) 0.0 else compactHeaderGuess))
      Some(4.0 + 2.0 + (if (stacked) 18.0 else 0.0) + math.max(InlineLayout.line, estimateText(m.text(), across)) +
        messageExtras(m))
    case _: ChatEntry.Marker => Some(42.0 - compactTrim * 2.0)
    case _ => None
  }

  // about how wide a compact header is (a time of day and a name)
  private def compactHeaderGuess: Double = 110.0

  // what goes with a message's words, near enough: the meta line, the line saying where it goes, its answers
  private def messageExtras(m: ChatEntry.Message): Double =
    (if (m.meta().nonEmpty || m.streaming()) 18.0 else 0.0) + (if (m.directionNow.nonEmpty) 20.0 else 0.0) +
      QuickReplies.estimate(m.repliesNow)

  // Markdown's height in a bubble's words `across` wide, near enough: a line of words is about 7 pixels a letter and 20
  // tall, a line of code 17, and a code block, a table's rows and a picture take what they do around them
  private def estimateText(text: String, across: Double): Double = {
    val perLine = math.max(8.0, across / 7.0)
    var height = 0.0
    var code = false
    var at = 0
    while (at <= text.length) {
      var end = text.indexOf('\n', at)
      if (end < 0) end = text.length
      // the line trimmed where it lies, nothing copied (every entry not drawn yet is guessed)
      var from = at
      var to = end
      while (from < to && text.charAt(from) <= ' ') from += 1
      while (to > from && text.charAt(to - 1) <= ' ') to -= 1
      if (to - from >= 3 && text.charAt(from) == '`' && text.charAt(from + 1) == '`' && text.charAt(from + 2) == '`') {
        if (!code) height += 46.0
        code = !code
      }
      else if (code) height += 17.0
      else if (from == to) height += 9.0
      else if (text.charAt(from) == '|') height += 31.0
      else if (to - from >= 2 && text.charAt(from) == '!' && text.charAt(from + 1) == '[') height += 220.0
      else height += 20.0 * math.ceil((to - from) / perLine)
      at = end + 1
    }
    height
  }

  /** `entry`, where it is a message. */
  def message(entry: Option[ChatEntry]): Option[ChatEntry.Message] = entry match {
    case Some(m: ChatEntry.Message) => Some(m)
    case _ => None
  }

  /** The clock (ms) what is kept out of sight is timed by (`evictAfter`), and how a wait is waited out: the platform's,
    * or a spec's own, which runs what falls due exactly when the spec says the time has passed (as `Ticker`'s). */
  private[everyui] var clock: () => Long = () => everyui.util.Clock.real()
  private[everyui] var after: (Double, () => Unit) => Unit = (seconds, f) => Platform.after(seconds, f)

  /** How far each scroll in `c` is scrolled (`ScrollContainer.offset`), in the order they are in it. */
  def scrollsOf(c: Component): Vector[Double] = scrollsIn(c).map(_.offset())

  // the scrolls in `c`, it first, then each child's in turn
  private def scrollsIn(c: Component): Vector[everyui.component.ScrollContainer] = {
    val own = c match {
      case s: everyui.component.ScrollContainer => Vector(s)
      case _ => Vector.empty
    }
    own ++ c.childComponents.flatMap(scrollsIn)
  }

  /** Each scroll in `c` taken back to `at` (as `scrollsOf` read them): at once where it is long enough already, else as
    * it grows, until it is there. */
  def scrollBack(c: Component, at: Vector[Double]): Unit = scrollsIn(c).zip(at).foreach { case (s, to) =>
    if (to > 0.0) {
      s.scrollTo(to)
      if (math.abs(s.offset() - to) >= 0.5) {
        val length = if (s.horizontal) s.content.size.width else s.content.size.height
        var waiting: Option[reactify.reaction.Reaction[Double]] = None
        waiting = Some(length.attach { _ =>
          s.scrollTo(to)
          if (math.abs(s.offset() - to) < 0.5 || s.takenApart) waiting.foreach { r =>
            length.reactions -= r
            waiting = None
          }
        })
      }
    }
  }
}
