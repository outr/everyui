package everyui.chat

import everyui.Color
import everyui.component.Component
import reactify.*

/** One thing in a conversation's transcript, in the order they happened: a message, a tool call, an agent's reasoning,
  * a note between them, or something of the app's own. `id` is stable for as long as the entry lives (the transcript
  * keeps its place, and anything it made for it, by the id), and what can change is reactive, so an entry is changed in
  * place (`reply.text @= reply.text() + chunk`) rather than replaced. `time` is when it happened (epoch milliseconds),
  * where that is known: it dates the transcript's day separators.
  *
  * {{{
  *   val reply = ChatEntry.message("m-42", helper, self = false, streaming = true, time = Some(now))
  *   entries @= entries() :+ reply
  *   reply.text @= reply.text() + chunk          // as it arrives
  *   reply.streaming @= false                    // once it is whole
  * }}} */
sealed abstract class ChatEntry {
  def id: String
  def time: Option[Long]

  /** The colour of a thin line down the entry's start edge, saying which thread or topic it is in: none (the default)
    * draws none, and entries one after another of the same colour draw one unbroken line (`Transcript.rails`). It can
    * be set or changed at any time, a message's thread known only after it arrives. Made the first time it is asked
    * for, so an entry never drawn and never given one costs nothing. */
  lazy val rail: Var[Option[Color]] = Var(None)
  /** What a screen reader says of the rail, after the entry (the topic's name): nothing by default. */
  lazy val railLabel: Var[Option[String]] = Var(None)
}

object ChatEntry {
  /** Something somebody said. `self` is the person using the app, whose messages sit at the end edge (right, in a
    * left-to-right language); everybody else's sit at the start, under their avatar and name. `text` grows while
    * `streaming`, and `meta` is an optional line under it from the app (the model, tokens, how long it took). Its
    * `reactions` (`ChatReaction`) show under it where the transcript shows them. */
  final class Message(val id: String, val author: Participant, val self: Boolean, val time: Option[Long] = None)
    extends ChatEntry {
    val text: Var[String] = Var("")
    val streaming: Var[Boolean] = Var(false)
    val meta: Var[Option[String]] = Var(None)
    /** What people reacted to it with, the app's to keep (`Transcript.reactionsEnabled` shows them). */
    val reactions: Var[List[ChatReaction]] = Var(Nil)

    // `attention`, `actions`, `highlights`, `direction`, `mark` and `replies`, made the first time they are asked for, so a
    // message given none costs nothing and nothing drawing it listens for them: what draws it is told (`made`) as one
    // is made
    private var attentionMade: Option[Var[Option[Attention]]] = None
    private var actionsMade: Option[Var[List[MessageAction]]] = None
    private var highlightsMade: Option[Var[Vector[MessageHighlight]]] = None
    private var directionMade: Option[Var[Option[MessageDirection]]] = None
    private var markMade: Option[Var[Option[MessageMark]]] = None
    private var repliesMade: Option[Var[List[QuickReply]]] = None
    private var revealMade: Option[everyui.motion.RevealCue] = None
    private[chat] var made: List[() => Unit] = Nil

    /** Whether it asks something of the person (`Attention`): None by default, an open question (`Attention.asking`)
      * edged and washed in the warning tone with words under it, or one set aside, its edge dimmed. It can be set,
      * changed and cleared at any time, and the bubble keeps its size. */
    def attention: Var[Option[Attention]] = attentionMade.getOrElse {
      val v: Var[Option[Attention]] = Var(None)
      attentionMade = Some(v)
      made.foreach(_())
      v
    }
    /** The app's own actions on it, under the bubble as small buttons with an icon and words ("Ignore"): none by
      * default, which makes nothing. They show on the message itself, always, where the transcript's
      * `messageActions` show beside one message at a time; the forward arrow on the message goes onto them first. */
    def actions: Var[List[MessageAction]] = actionsMade.getOrElse {
      val v: Var[List[MessageAction]] = Var(Nil)
      actionsMade = Some(v)
      made.foreach(_())
      v
    }
    /** Passages of it highlighted where they are (`MessageHighlight`): the questions to the person in a long reply, each
      * on a wash of its tone wherever it lies, in a paragraph, a list item or a table cell, never in code. None by
      * default, which makes nothing. Set, changed or cleared at any time, the message is marked again in place; set
      * while it streams, one is marked once its words have arrived. Where it also asks (`Attention.Asking`), the
      * words under the bubble say how many there are ("2 questions for you") and a press on them (Enter, OK) brings
      * each into view in turn. Only a message drawn as Markdown shows them: by default, or by an app's render whose
      * words hold it (`MessageWords`). */
    def highlights: Var[Vector[MessageHighlight]] = highlightsMade.getOrElse {
      val v: Var[Vector[MessageHighlight]] = Var(Vector.empty)
      highlightsMade = Some(v)
      made.foreach(_())
      v
    }
    /** Where it goes or came from, where that is not this conversation (`MessageDirection`): None by default; "To
      * everyui" for a reply its author sent elsewhere, "From NaboTV" for one come from elsewhere. Its bubble says so in
      * a small line over its words with the other party's face, edged and washed in a tone of its own; it is never
      * grouped with its author's other messages, nor they with it; and a screen reader hears it before its words. Set,
      * changed or cleared at any time, the bubble is drawn again in place. */
    def direction: Var[Option[MessageDirection]] = directionMade.getOrElse {
      val v: Var[Option[MessageDirection]] = Var(None)
      directionMade = Some(v)
      made.foreach(_())
      v
    }
    /** How far it has come (`MessageMark`), as a small mark beside its time: a clock while it is sending, a check
      * once sent, in a circle once delivered, in a filled one once read, its words in a tip on it and heard with the time. None by
      * default, which makes nothing. After the time over a group's first message and after the time at the foot of the
      * rest; alone there where no time shows. Set, changed or cleared at any time, only the mark is drawn again: the
      * row is kept, and its height as the mark moves on. */
    def mark: Var[Option[MessageMark]] = markMade.getOrElse {
      val v: Var[Option[MessageMark]] = Var(None)
      markMade = Some(v)
      made.foreach(_())
      v
    }
    /** Answers the person can give it with one press (`QuickReply`): chips under the bubble, over its `actions`, in the
      * theme's accent and a thumb's height on a touch screen; none by default, which makes nothing. Replies with a
      * `group` show under their group's words, a group to each question it asks. A press runs the reply's action and
      * shows it pressed, the rest of its group dimmed but still pressable, until the replies change (the app clears them
      * once the question is answered). Set, changed or cleared at any time, only its chips are made again. */
    def replies: Var[List[QuickReply]] = repliesMade.getOrElse {
      val v: Var[List[QuickReply]] = Var(Nil)
      repliesMade = Some(v)
      made.foreach(_())
      v
    }
    /** Its words scrambled in as they arrive (`everyui.motion.RevealCue`): the app plays it once, as the message comes
      * (`reply.reveal.play()`), and the bubble drawing it then, or the first drawn for it within `RevealCue.patience`,
      * scrambles its words in (`everyui.motion.Reveal`), each letter settling from the first to the last over half a
      * second. Kept with the message, not the bubble: a bubble made again for it (scrolled back to, a row the
      * transcript let go and made again) shows the words as they are. Made the first time it is asked for, so a message
      * never revealed costs nothing. */
    def reveal: everyui.motion.RevealCue = revealMade.getOrElse {
      val c = new everyui.motion.RevealCue
      revealMade = Some(c)
      made.foreach(_())
      c
    }
    // which of `replies` were pressed, by group, for the list they were pressed in (none for any other)
    private[chat] var pressedReplies: Option[(List[QuickReply], Map[Option[String], Int])] = None
    private[chat] def pressedNow(list: List[QuickReply]): Map[Option[String], Int] =
      pressedReplies.filter(_._1 eq list).map(_._2).getOrElse(Map.empty)
    /** What it asks, and its actions, as they stand, without making either: followed where they have been made. */
    private[chat] def attentionNow: Option[Attention] = attentionMade.flatMap(_())
    private[chat] def actionsNow: List[MessageAction] = actionsMade.map(_()).getOrElse(Nil)
    private[chat] def attentionKept: Boolean = attentionMade.nonEmpty
    private[chat] def actionsKept: Boolean = actionsMade.nonEmpty
    private[chat] def highlightsNow: Vector[MessageHighlight] = highlightsMade.map(_()).getOrElse(Vector.empty)
    private[chat] def highlightsKept: Boolean = highlightsMade.nonEmpty
    private[chat] def directionNow: Option[MessageDirection] = directionMade.flatMap(_())
    private[chat] def directionKept: Boolean = directionMade.nonEmpty
    private[chat] def markNow: Option[MessageMark] = markMade.flatMap(_())
    private[chat] def markKept: Boolean = markMade.nonEmpty
    private[chat] def repliesNow: List[QuickReply] = repliesMade.map(_()).getOrElse(Nil)
    private[chat] def repliesKept: Boolean = repliesMade.nonEmpty
    private[chat] def revealKept: Boolean = revealMade.nonEmpty
  }

  /** A tool call, as one line: what it does (`summary`) and how it stands. `details` makes what there is to see of it
    * (its input and output as text, an image, a table): made the first time the line is opened, and kept. The summary
    * is inline Markdown ("Read `src/A.scala`"): code, bold and slanted words drawn as a message draws them
    * (`everyui.markdown.MarkdownLine`), wrapped within its card where it is too long for its line, or cut to one line
    * with an ellipsis where the transcript says so (`Transcript.oneLineSummaries`).
    *
    * `lead` is what goes first on the line (`ActivityLead`): by default the status mark alone; somebody's avatar, a
    * ring turning around it while the call runs and the status on its corner once it has; or an icon, with the status
    * on its corner. `body` is a short text under the summary, shown without opening the line (the message that was
    * sent, the command that ran): Markdown, drawn as the transcript draws a message's words, cut to the transcript's
    * `bodyLines` and shown whole once the line is opened. Empty by default.
    *
    * `aside` is a quiet note, inline Markdown too, after the summary on its line (when it ran, how long it took, what
    * it cost: "9:42:13 AM · 1.2 s"), muted and a little smaller, wrapped under the summary where the line has no room
    * for both and never cut;
    * `asideHint` is what a tip on it says (the pointer resting on it, or the keys bringing the transcript's cursor to
    * the call) and is read out after the summary and the aside. Both are empty by default, and an empty aside takes no
    * room. Nothing ticks for it: an app showing a running call's time binds it to `everyui.util.Clock.now` itself, and
    * sets it once the call has run (or lets the binding go with the conversation): the clock, and the language a time
    * is said in (`ChatTime.span`), hold an entry for as long as it is bound to them. */
  final class Activity(val id: String, val details: Option[() => Component] = None, val time: Option[Long] = None)
    extends ChatEntry {
    val summary: Var[String] = Var("")
    val status: Var[ActivityStatus] = Var(ActivityStatus.Running)
    val expanded: Var[Boolean] = Var(false)
    val lead: Var[ActivityLead] = Var(ActivityLead.None)
    val body: Var[String] = Var("")
    val aside: Var[String] = Var("")
    val asideHint: Var[String] = Var("")
    // whether its body, as last drawn, was cut short: it then opens, to be read whole
    private[chat] val cut: Var[Boolean] = Var(false)

    /** Whether it opens: onto its details, or its body cut short. */
    def opens: Boolean = details.nonEmpty || cut()
  }

  /** An agent's reasoning as it goes, begun at `started` (epoch milliseconds); `done` once it has, with how long it took
    * (milliseconds). Closed it is one line with the time taken so far; opened, the words. */
  final class Thinking(val id: String, val started: Long) extends ChatEntry {
    val text: Var[String] = Var("")
    val done: Var[Option[Long]] = Var(None)
    val expanded: Var[Boolean] = Var(false)
    def time: Option[Long] = Some(started)
  }

  /** A note between the rest, centred and quiet: "Topic renamed: Budget", a date. Its `time`, where it is given one,
    * dates it for the day separators and shows after its words in the same quiet style ("Agent restarted while idle ·
    * 7:02 AM"), following the clock as a message's does, its exact time in a tip (`Transcript.markerTimes`); with
    * none, its words alone. */
  final class Marker(val id: String, val time: Option[Long] = None) extends ChatEntry {
    val text: Var[String] = Var("")
  }

  /** The app's own component in the flow: an approval with its buttons, a sign-in form, a choice of options. `make` is
    * called once, the first time the entry shows, and what it makes is kept (with whatever was typed or chosen in it)
    * until the entry leaves the transcript. It can take the focus. */
  final class Custom(val id: String, val make: () => Component, val time: Option[Long] = None) extends ChatEntry

  def message(id: String, author: Participant, self: Boolean, text: String = "", time: Option[Long] = None,
              streaming: Boolean = false, meta: Option[String] = None, rail: Option[Color] = None,
              direction: Option[MessageDirection] = None, replies: List[QuickReply] = Nil,
              mark: Option[MessageMark] = None): Message = {
    val m = new Message(id, author, self, time)
    m.text @= text
    m.streaming @= streaming
    m.meta @= meta
    if (direction.nonEmpty) m.direction @= direction
    if (replies.nonEmpty) m.replies @= replies
    if (mark.nonEmpty) m.mark @= mark
    railed(m, rail)
  }

  def activity(id: String, summary: String, status: ActivityStatus = ActivityStatus.Running,
               details: Option[() => Component] = None, time: Option[Long] = None,
               lead: ActivityLead = ActivityLead.None, body: String = "", rail: Option[Color] = None,
               aside: String = "", asideHint: String = ""): Activity = {
    val a = new Activity(id, details, time)
    a.summary @= summary
    a.status @= status
    a.lead @= lead
    a.body @= body
    a.aside @= aside
    a.asideHint @= asideHint
    railed(a, rail)
  }

  def thinking(id: String, started: Long, text: String = "", done: Option[Long] = None,
               rail: Option[Color] = None): Thinking = {
    val t = new Thinking(id, started)
    t.text @= text
    t.done @= done
    railed(t, rail)
  }

  def marker(id: String, text: String, time: Option[Long] = None, rail: Option[Color] = None): Marker = {
    val m = new Marker(id, time)
    m.text @= text
    railed(m, rail)
  }

  def custom(id: String, make: () => Component, time: Option[Long] = None, rail: Option[Color] = None): Custom =
    railed(new Custom(id, make, time), rail)

  // `e` with its rail, where it is given one (and the rail left unmade where it is not)
  private def railed[E <: ChatEntry](e: E, rail: Option[Color]): E = {
    if (rail.nonEmpty) e.rail @= rail
    e
  }

  /** A tool call's `details` as plain text: what went in, then what came out, each under a small heading, wrapped to the
    * width the transcript gives it. */
  def textDetails(input: String, output: String): () => Component = () => ActivityView.textDetails(input, output)
}
