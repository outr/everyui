package everyui.chat

import everyui.async.Task
import everyui.component.{Component, Container}
import everyui.event.Key
import everyui.theme.Theme
import reactify.*

/** A whole conversation: the transcript, a status bar over the composer (who is working, unless they show in the
  * transcript, `workingInline`, and the connection while it is not connected), and the composer, which is the app's
  * (`composer`: whatever it types with; none where the conversation is only read, as on a television). Everything it
  * shows is plain reactive data, and everything it does goes to the app's callbacks (a working agent's cancel, the
  * connection's retry), so it knows nothing of what is at the other end.
  *
  * {{{
  *   val chat = new ChatView(entries, loadOlder = Some(() => server.before(entries().headOption)),
  *     working = agentsAtWork, connection = socketState, composer = Some(new Composer(...)))
  *   chat.size.width := ui.size.width()
  *   chat.size.height := ui.size.height()
  *   ui.children += chat
  * }}} */
class ChatView(val entries: Var[Vector[ChatEntry]],
               loadOlder: Option[() => Task[Vector[ChatEntry]]] = None,
               val working: Var[Vector[Working]] = Var(Vector.empty),
               val connection: Var[ConnectionState] = Var(ConnectionState.Connected),
               composer: Option[Component] = None,
               render: (Val[String], Val[Double]) => Component = MessageMarkdown.render) extends Container {
  val transcript: Transcript = new Transcript(entries, loadOlder, render)
  val status: StatusBar = new StatusBar(working, connection, transcript.ticker.now)
  status.onAuthor := transcript.onAuthor()
  /** What a press on an author's avatar or name does, in the transcript and the status bar: the app's handler, or with
    * none their picture over the screen (`AuthorPressed.showPicture`). */
  def onAuthor: Var[Option[AuthorPressed => Unit]] = transcript.onAuthor
  /** The names a message mentions as "@" and the name, drawn as mentions (`Transcript.mentions`). */
  def mentions: Var[Set[String]] = transcript.mentions
  /** What a press on a mention does (`Transcript.onMention`). */
  def onMention: Var[Option[MentionPressed => Unit]] = transcript.onMention
  /** Whether messages' reactions show, and can be added and taken away (`Transcript.reactionsEnabled`). */
  def reactionsEnabled: Var[Boolean] = transcript.reactionsEnabled
  /** Why reactions cannot be added or taken away for now, their controls kept in place out of use
    * (`Transcript.reactionsUnavailable`). */
  def reactionsUnavailable: Var[Option[String]] = transcript.reactionsUnavailable
  /** A reaction pressed (`Transcript.onReact`). */
  def onReact: Channel[Reacted] = transcript.onReact
  /** Whether the transcript keeps room at the start edge for the entries' rails (`ChatEntry.rail`,
    * `Transcript.rails`). */
  def rails: Var[Boolean] = transcript.rails
  /** The entry with id `entryId` brought into view, earlier entries fetched until it is there (`Transcript.reveal`). */
  def reveal(entryId: String, align: Double = 0.0, found: Boolean => Unit = _ => ()): Unit =
    transcript.reveal(entryId, align, found)
  /** Whether who is working shows in the transcript, a row each after the newest entry, laid out as everybody else's
    * messages are, with what they are doing wrapped (cut to a few lines, with Show more), for how long, and the
    * control to cancel it (`Transcript.working`), rather than a line each in the status bar, which then says only how
    * the connection stands. Off by default. */
  val workingInline: Var[Boolean] = own(Var(false))
  transcript.working := (if (workingInline()) working() else Vector.empty)
  status.showsWorking := !workingInline()
  /** What types the messages: the app's, filling the width at the bottom; none, and the transcript takes the room. */
  val composerSlot: Var[Option[Component]] = own(Var(composer))

  /** A slim strip of the app's just above the composer (and the status bar on it), the full width: what goes on in
    * the background, say, unfolding upward into its list as it grows. It takes no room while it is None, or while what
    * it holds takes none; the transcript gives up what it takes. */
  val stripSlot: Var[Option[Component]] = own(Var(None))

  private val below: Val[Double] = own(Val(composerSlot().map(_.size.height()).getOrElse(0.0)))
  private val stripHeight: Val[Double] = own(Val(stripSlot().filter(_.visible()).map(_.size.height()).getOrElse(0.0)))

  transcript.size.width := size.width()
  transcript.size.height := math.max(0.0, size.height() - status.size.height() - stripHeight() - below())
  status.size.width := size.width()
  status.position.top := transcript.size.height() + stripHeight()
  backgroundColor := Theme.background()
  size.width @= 400.0
  size.height @= 600.0
  children ++= List(transcript, status)

  private var placed: Option[Component] = None
  private def place(next: Option[Component]): Unit = {
    placed.foreach { c =>
      children -= c
      Component.unbind(c.size.width)
      Component.unbind(c.position.top)
    }
    placed = next
    next.foreach { c =>
      c.size.width := size.width()
      c.position.left @= 0.0
      c.position.top := size.height() - c.size.height()
      children += c
      transcript.exitFocus(Key.ArrowDown, c)
    }
    // the status bar sits on the composer's card: rounded as it is, so round corners are not set against square ones
    next match {
      case Some(c: Composer) => status.radius := c.cornerRadius()
      case _ => status.radius @= 0.0
    }
    if (next.isEmpty) transcript.dropExit(Key.ArrowDown)
  }
  composerSlot.attach(c => place(c))
  place(composerSlot())

  private var stripped: Option[Component] = None
  // the strip under the transcript, before the status bar and the composer in the order the keys and a screen reader
  // take
  private def placeStrip(next: Option[Component]): Unit = {
    stripped.foreach { c =>
      children -= c
      Component.unbind(c.size.width)
      Component.unbind(c.position.top)
    }
    stripped = next
    next.foreach { c =>
      c.size.width := size.width()
      c.position.left @= 0.0
      c.position.top := transcript.size.height()
      children @= children().patch(children().indexWhere(_ eq transcript) + 1, List(c), 0)
    }
  }
  stripSlot.attach(c => placeStrip(c))

  /** Its transcript's first screen made now, `width` by `height`, off the screen: for a conversation the person is
    * likely to open next (a phone's favourite workspaces), made at idle so that showing it costs nothing then. It is
    * as big as it will be shown, its rows those it shows at the bottom, made a slice at a time where rows are sliced
    * (`VirtualList.slice`, on Android), so the frames meanwhile are not held up. Not shown within the transcript's
    * `evictAfter` (two minutes by default), its rows are let go, as a view set aside lets them go, and made again as it
    * is shown; the view itself is the app's to dispose of, shown or not.
    * {{{
    *   val next = new ChatView(entries)
    *   next.prepare(ui.size.width(), ui.size.height())
    *   // later, on the tap:
    *   next.size.width := ui.size.width()
    *   next.size.height := ui.size.height()
    *   ui.children += next
    * }}} */
  def prepare(width: Double, height: Double): Unit = {
    size.width @= width
    size.height @= height
    transcript.prepare()
  }

  override def focus(): Unit = transcript.focus()
  override def kind: String = "ChatView"
}
