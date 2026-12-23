package everyui.chat

import everyui.Color
import everyui.component.{Component, Container}
import everyui.component.types.Semantics
import everyui.list.ListRow
import everyui.render.Platform
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A row of a `Transcript`, handed entry after entry as it scrolls: it makes the view for the entry it is given (a
  * message, a tool call, reasoning, a note, the app's own component) and is as tall as that is. A view is taken apart
  * when the row moves on, except what the transcript keeps (an app's component, a tool call's details), which is only
  * handed back. Under the transcript's cursor, with the focus on it, the row is lit. An entry with a rail
  * (`ChatEntry.rail`) has it drawn the row's whole height at its start edge, the view after the room the transcript
  * keeps for it (`Transcript.rails`). */
class ChatRow(transcript: Transcript) extends ListRow[ChatEntry] {
  private val view: Var[Option[Component]] = own(Var(None))
  // the entry's rail, where it has one
  private val railColor: Val[Option[Color]] = own(Val(item().flatMap(_.rail())))
  // what the view was made for: the entry, and whether it led its group
  private var madeFor: Option[ChatEntry] = None
  private var madeLeading = false
  // the entry as its parts were handed it (a message's, a tool call's), and whether its rail is drawn: always, but for a
  // message whose part draws none (its "rail" decorator taken away or replaced)
  private var handed: Option[MessageCtx] = None
  private var railOn: Boolean = true
  // what the app drew in the room before the row, where it drew something
  private var gutterView: Option[Component] = None
  // where the view sits in it under the conversation's look (`ConversationLook.rows`): as it is, for most
  private var place: RowPlace = RowPlace.asIs

  size.height := view().map { v =>
    if (place.still) v.size.height() else math.max(0.0, v.size.height() + place.above + place.below)
  }.getOrElse(0.0)
  backgroundColor := (if (current() && cursorShown()) FocusLook.fillOf(Theme.accent().withAlpha(0.08)) else Color.Clear)
  borderWidth := (if (current() && cursorShown()) 1.0 else 0.0)

  // (the list hands a row its place and its item one after the other: a view is made once both are this entry's, not
  // for the entry at the place it had, then again)
  private def rebuild(): Unit = if (item().forall(e => transcript.list.itemAt(index()).exists(_ eq e))) {
    val wanted = item()
    val leading = wanted.exists(e => transcript.leads(index(), e))
    val same = if (wanted.isEmpty || madeFor.isEmpty) wanted.isEmpty && madeFor.isEmpty
      else (wanted.get eq madeFor.get) && leading == madeLeading
    if (!same) {
      view().foreach { v =>
        v match {
          case c: CustomView => c.release()
          case a: ActivityView => a.release()
          case _ =>
            handed.flatMap(_.activityDrawn).foreach(_.release())
            // (an app's component drawn by a part of the app's round EveryUI's view: handed back all the same)
            if (handed.isEmpty) ChatRow.release(v)
        }
        gutterView.foreach { g =>
          children -= g
          g.dispose()
        }
        gutterView = None
        // what the transcript keeps for the entry is out of sight now, and let go a while after (`evictAfter`)
        madeFor.foreach(e => transcript.hid(e.id))
        children -= v
        v.dispose()
      }
      madeFor = wanted
      madeLeading = leading
      handed = None
      place = wanted.map(transcript.rowPlace).getOrElse(RowPlace.asIs)
      // laid out once it is in the row: in the page, where the web reads its sizes with the rest of the turn's, rather
      // than part by part as it is made out of it, each read laying the page out again
      everyui.layout.LayoutPass.batch {
        val made = wanted.map(e => transcript.viewFor(e, leading, this))
        made.foreach { v =>
          if (place.still) v.position.left := ListRow.along(transcript.gutter(), v.size.width(), size.width())
          else {
            // (moved along by where the look starts it, from where its view does; and down by the room over it)
            val p = place
            def from: Double =
              if (p.faceInLine) transcript.transcriptLook.side else transcript.transcriptLook.indent(inner)
            v.position.left := ListRow.along(transcript.gutter() + p.start.map(s => s(full) - from).getOrElse(0.0),
              v.size.width(), size.width())
            v.position.top @= p.above
          }
          children += v
        }
        // what the app draws in the room before the row (`parts.gutter`), where it draws something
        gutterView = wanted.flatMap(e => transcript.gutterFor(e, leading, this))
        gutterView.foreach { g =>
          g.position.left := ListRow.along(0.0, g.size.width(), size.width())
          children += g
        }
        view @= made
        val on = handed.forall(c => c.message.isEmpty || c.railed)
        if (on != railOn) {
          railOn = on
          if (railMade) railLine.visible := railColor().nonEmpty && railOn
        }
      }
    }
  }

  /** How wide the view is: the row, less the room kept for the rails (as wide as the look lays its kind out in,
    * `RowPlace.width`, where it says). */
  private[chat] def inner: Double = if (place.width.isEmpty) full else place.width.get(full)
  /** Whether somebody at work is drawn with their face in their name's line, from the side margin, whatever the width
    * (`RowPlace.faceInLine`). */
  private[chat] def faceInLine: Boolean = place.faceInLine
  // the row, less the room kept for the rails
  private def full: Double = size.width() - transcript.gutter()

  // ---- a rail (ChatEntry.rail): its line made the first time the row shows one, so others have none ----
  /** The line down the row's start edge in its entry's rail colour, the row's whole height (the space above the entry
    * too), so that rows one after another of the same colour draw one unbroken line. */
  private[chat] lazy val railLine: Container = new Container {
    size.width @= transcript.transcriptLook.railWidth
    size.height := ChatRow.this.size.height()
    backgroundColor := railColor().getOrElse(Color.Clear)
    visible := railColor().nonEmpty && railOn
    position.left := ListRow.along(transcript.transcriptLook.railInset, transcript.transcriptLook.railWidth,
      ChatRow.this.size.width())
  }
  private var railMade = false
  private def makeRail(): Unit = if (!railMade) {
    railMade = true
    children += railLine
  }
  railColor.attach(c => if (c.nonEmpty) makeRail())

  /** The rail's line, where the row has made one. */
  private[chat] def rail: Option[Container] = if (railMade) Some(railLine) else None
  /** The view of its entry, where it has one. */
  private[chat] def shown: Option[Component] = view()

  /** The message it shows, where it shows one: EveryUI's own view of it, within what its part drew. */
  private[chat] def message: Option[MessageView] = view() match {
    case Some(m: MessageView) => Some(m)
    case Some(_) => handed.flatMap(_.view)
    case _ => None
  }

  /** The entry as its parts are handed it, while it shows a message or a tool call (`Transcript.parts`). */
  private[chat] def context: Option[MessageCtx] = handed
  private[chat] def hand(c: MessageCtx): Unit = handed = Some(c)

  /** Its view made again, whatever it was made for: the parts it is drawn by changed. */
  private[chat] def remake(): Unit = {
    madeFor = None
    rebuild()
  }

  /** Its name to a screen reader (`Transcript.named`), which holds still while a running call's time moves on, and what
    * is heard after it (`Transcript.describedOf`), which follows it; bound again once what its message asks is made
    * (`ChatEntry.Message.attention`), which it could not follow before. */
  private[chat] def resay(): Unit = {
    semantics := item().map(e => Semantics("listitem", label = transcript.named(e, heard()))).getOrElse(Semantics.Plain)
    accessibleDescription := item().map(transcript.describedOf).getOrElse("")
  }

  // ---- a message's words in its name: taken up at most every `Transcript.nameEvery` seconds while they stream in ----

  // the words its name says, for a message; the message they are of, and what it was listened to with
  private val heard: Var[Option[String]] = own(Var(None))
  private var hearing: Option[ChatEntry.Message] = None
  private var unhear: () => Unit = () => ()
  private var due = false
  private def hear(): Unit = {
    val m = item() match {
      case Some(m: ChatEntry.Message) => Some(m)
      case _ => None
    }
    if (!(m.isEmpty && hearing.isEmpty) && !m.exists(x => hearing.exists(_ eq x))) {
      unhear()
      unhear = () => ()
      hearing = m
      m.foreach { x =>
        val words = x.text.attach(_ => took(x))
        val streams = x.streaming.attach(_ => took(x))
        unhear = () => {
          x.text.reactions -= words
          x.streaming.reactions -= streams
        }
      }
      heard @= m.map(_.text())
    }
  }
  // the words taken up at once, or while they stream in once `nameEvery` has passed since they last were
  private def took(m: ChatEntry.Message): Unit =
    if (!m.streaming()) heard @= Some(m.text())
    else if (!due) {
      due = true
      Platform.after(Transcript.nameEvery, () => {
        due = false
        if (hearing.exists(_ eq m) && !takenApart) heard @= Some(m.text())
      })
    }
  onDispose(() => unhear())

  /** Its view made again where its entry now leads its group and did not, or no longer does (`Transcript.regroup`). */
  private[chat] def regroup(): Unit = rebuild()

  hear()
  resay()
  item.attach { _ =>
    hear()
    rebuild()
    transcript.rowMoved(this)
  }
  index.attach(_ => rebuild())

  override def kind: String = "ChatRow"
}

object ChatRow {
  /** What the transcript keeps in `c` (an app's component, a tool call's details), handed back before `c` is taken
    * apart: `c` itself, or what an app's part drew round it. */
  private[chat] def release(c: Component): Unit = c match {
    case v: CustomView => v.release()
    case a: ActivityView => a.release()
    case box: Container => box.children().foreach(release)
    case _ => ()
  }
}
