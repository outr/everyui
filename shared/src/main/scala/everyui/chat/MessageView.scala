package everyui.chat

import everyui.Color
import everyui.component.{Button, ButtonStyle, Component, Container, Row, TextView}
import everyui.component.types.{FontWeight, TextDirection}
import everyui.event.{Key, KeyEvent}
import everyui.focus.Focus
import everyui.i18n.{Direction, Words}
import everyui.keymap.Chord
import everyui.kit.Spinner
import everyui.list.ListRow
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys, Policy, Stack, StackItem}
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** A message in the transcript, `width` wide: a bubble of its words (`render` makes them), at the start edge under the
  * author's avatar and name, or at the end edge for the person using the app. A message that `leads` its group has the
  * avatar, the name and when it was said (`now` keeps "5m" current); the rest of the group sit close under it. Under
  * the bubble go the app's `meta` line and, while the words are still arriving, a small spinner. When it was said has
  * its date too unless the transcript names the days (`dated`). The words can be selected and copied
  * (`Component.selectable`). A click on the avatar or the name is `pressAuthor`, under the hand where it `answers`.
  *
  * What is over its words in the bubble (`over`: by default "direction") and under the bubble (`under`: by default
  * "attention", "replies", "reactions", "meta" and "actions") are places in order (`MessageView.over` and `under`, or
  * its transcript's), which the app adds to, reorders or takes from: one of the app's (`StackItem`) shows what it gives
  * for the message (`MessageCtx`), at the bubble's edge, in its place in the order, and the forward arrow goes through
  * the places in that order. EveryUI's own places are drawn by the view itself (their `view` gives nothing).
  *
  * Where the transcript shows reactions (`reacting`), the message's (`ChatEntry.Message.reactions`) go under the bubble
  * as small pills, an emoji and how many, the person's own lit, who reacted in each one's tip: a click on one adds the
  * person's or takes it away (`react`), and a "+" after them opens a picker for another (`addReaction`). While they
  * cannot be added or taken away (`unavailable`: `Transcript.reactionsUnavailable`) they still show, the "+" drawn out
  * of use (`Theme.dim`) and saying "Add reaction: <reason>", and a press on any of them is `refused` the reason
  * (a toast) rather than heard; each follows it as it changes, nothing made again.
  *
  * A message that asks something of the person (`ChatEntry.Message.attention`) has its bubble edged and washed in the
  * warning tone, its words, where it has any, under the bubble; one set aside, the edge dimmed. Neither moves the
  * bubble. Asking while it shows, it is said (`announce`). How the bubble is drawn as it stands is `tone`'s
  * (`Transcript.bubbleTone`). The app's own actions on it (`ChatEntry.Message.actions`) go under everything else as
  * small buttons with an icon and words, made only while it has some: the arrows go along them, Up, Down, Escape and
  * Back to `out`, and on past the last is `onward`. Neither is listened for until the app makes it; `kept` is told as
  * what it asks is first made, for what reads it out.
  *
  * Its answers (`ChatEntry.Message.replies`) go under the bubble and the words saying it asks, over the rest, as chips
  * (`QuickReplies`), made only while it has some: the forward arrow comes to them after those words and before the
  * actions, Up and Down go between the message, the chips and the actions.
  *
  * Its highlighted passages (`ChatEntry.Message.highlights`) are marked in its words where they are drawn as Markdown
  * (`MessageMarkdown`, or any render's words holding it: `MessageWords`), unless it is made not `highlighted` (a
  * transcript marks them through its "highlights" decorator, `Transcript.parts`). Where it asks too, the words under
  * the bubble count them ("2 questions for you") where they are the default's, and a press on them (a click, Enter, a
  * remote's OK) brings the next into view (`reveal`), from the first again after the last, and says it; the forward
  * arrow on the message comes to them before its actions.
  *
  * On a phone (`width` under `Transcript.narrow`) everybody else's avatar goes small at the start of the name's line,
  * and the bubble under them takes all the width but the side margins. */
class MessageView(m: ChatEntry.Message, leads: Boolean, width: => Double, now: Val[Long],
                  render: (Val[String], Val[Double]) => Component, dated: Boolean = true,
                  pressAuthor: () => Unit = () => (), answers: => Boolean = false,
                  reacting: => Boolean = false, react: (String, Boolean) => Unit = (_: String, _: Boolean) => (),
                  addReaction: Component => Unit = (_: Component) => (), announce: String => Unit = (_: String) => (),
                  out: Option[Component] = None, onward: () => Unit = () => (),
                  kept: () => Unit = () => (), reveal: Component => Unit = (_: Component) => (),
                  regroup: () => Unit = () => (), highlighted: Boolean = true,
                  tone: ChatEntry.Message => BubbleTone = Transcript.bubbleTone(),
                  over: Stack[MessageCtx] = MessageView.over, under: Stack[MessageCtx] = MessageView.under,
                  context: Option[MessageCtx] = None, unavailable: => Option[String] = None,
                  refused: String => Unit = (_: String) => ()) extends Container {
  // the sizes it is drawn at, and the room of the transcript it is in (`MessageView.defaults.look`), read as it is made
  private val messageLook: MessageViewLook = MessageView.defaults.look()
  private def rowsLook: TranscriptLook = messageLook.rows
  private val top: Double = if (leads) rowsLook.groupGap else rowsLook.lineGap
  /** The message as the places over and under its bubble are handed it. */
  val ctx: MessageCtx = context.getOrElse(new MessageCtx(m, leads, None, () => width))
  ctx.drawn = Some(this)
  // the places over its words and under its bubble, in order, as they were when it was made
  private val overItems: List[StackItem[MessageCtx]] = over.items.get
  private val underItems: List[StackItem[MessageCtx]] = under.items.get
  private def ownsOver(item: StackItem[MessageCtx]): Boolean = overItems.exists(_ eq item)
  private def ownsUnder(item: StackItem[MessageCtx]): Boolean = underItems.exists(_ eq item)

  // the author's name, over everybody else's messages alone: one made for the person's own was never placed, and its
  // binding to the theme held the whole view for as long as the page was open
  private val name: Option[TextView] = if (m.self) None else Some(ownView(new TextView {
    content @= m.author.name
    direction @= TextDirection.Auto
    font.size @= messageLook.namePoints
    font.weight @= FontWeight.SemiBold
    color := Theme.text()
  }))
  private val when: TextView = new TextView {
    content := m.time.map(t => ChatTime.relative(t, now(), dated)).getOrElse("")
    direction @= TextDirection.Auto
    font.size @= messageLook.smallPoints
    color := Theme.muted()
  }
  m.time.foreach(t => when.tooltip @= everyui.util.Format.time(t))
  private val header: Container = name match {
    case Some(n) => Row(messageLook.headerGap, middle = true)(n, when)
    case None => Row(messageLook.headerGap, middle = true)(when)
  }
  header.visible @= leads

  // the words as they are drawn: as the message has them, but while they stream in taken up once a frame however many
  // tokens came in it, and not while it is out of sight (a tab behind another, the window away: `isActive`), all that
  // came taken up at once as it shows again; a token then costs nothing but its own words until it is drawn
  private val shownWords: Var[String] = own(Var(wordsNow()))
  private def wordsNow(): String = if (m.text().isEmpty && m.streaming()) "…" else m.text()
  private var frameDue = false
  private var watching = false
  private def took(): Unit =
    if (!m.streaming()) shownWords @= wordsNow()
    else {
      if (!watching) {
        watching = true
        isActive.attach(on => if (on) shownWords @= wordsNow())
      }
      if (!frameDue && isActive()) {
        frameDue = true
        Platform.nextFrame(() => {
          frameDue = false
          if (!takenApart && isActive()) shownWords @= wordsNow()
        })
      }
    }
  follow(m.text, (_: String) => took())
  follow(m.streaming, (_: Boolean) => took())
  private val words: Component = render(shownWords,
    own(Val(rowsLook.widest(width) - rowsLook.padX * 2.0)))
  // there to be read and copied: a drag selects them, on into the next message
  words.selectable @= true
  private[chat] val bubble: Container = new Container {
    size.width := math.max(rowsLook.padX * 2.0 + messageLook.least, words.size.width() + rowsLook.padX * 2.0)
    size.height := words.size.height() + rowsLook.padY * 2.0
    radius @= messageLook.corner
    children += words
  }
  words.position.left := ListRow.along(rowsLook.padX, words.size.width(), bubble.size.width())
  words.position.top @= rowsLook.padY

  private val meta: TextView = new TextView {
    content := m.meta().getOrElse("")
    direction @= TextDirection.Auto
    font.size @= messageLook.smallPoints
    color := Theme.muted()
    maxWidth := rowsLook.widest(width)
  }
  // (placed only where the transcript has a "meta" place under the bubble: taken apart with the view either way)
  private val footer: Container = ownView(Row(messageLook.footerGap, middle = true)(meta))
  // the small spinner before the meta line while the words are still arriving, made only then: a message done with
  // keeps none, nor its turning
  private var spinner: Option[Spinner] = None
  private def spin(on: Boolean): Unit =
    if (on && spinner.isEmpty) {
      val made = new Spinner(messageLook.spinner, () => Theme.muted())
      spinner = Some(made)
      footer.children @= made +: footer.children()
    }
    else if (!on) spinner.foreach { s =>
      spinner = None
      footer.children -= s
      s.dispose()
    }
  if (ownsUnder(MessageView.metaItem)) {
    follow(m.streaming, spin)
    spin(m.streaming())
  }
  /** The spinner under the bubble, while the words are still arriving. */
  private[chat] def spinning: Option[Spinner] = spinner

  // the reactions under the bubble, made while the transcript shows them: on one line as wide as they are, or wrapped
  // at the bubble's widest
  private val reacted: Container = ownView(new Container {
    layout @= Some(everyui.layout.FlowLayout(messageLook.gap, messageLook.gap))
  })
  private val reactions: Boolean = ownsUnder(MessageView.reactionsItem)
  private val reactionsShown: Val[Boolean] = own(Val(reactions && reacting && m.reactions().nonEmpty))
  // why they cannot be added or taken away for now, made only once they are drawn (most messages have none)
  private lazy val refusal: Val[Option[String]] = own(Val(unavailable))
  // a press on a reaction or the "+": refused the reason while there is one, else `act`
  private def pressed(act: () => Unit): Unit = refusal() match {
    case Some(why) => refused(why)
    case None => act()
  }
  private def pills(): Unit = if (reacting && reactions) {
    val made: Vector[Component] = m.reactions().toVector.map(pill) :+ adder()
    reacted.children.replaceMaking(made)
  }
  private def pill(r: ChatReaction): Component = new Container {
    // one of the app's own emoji (its `:name:`) as its picture
    private val glyph: Component = everyui.emoji.CustomEmoji.of(r.emoji)
      .map(e => new everyui.emoji.CustomEmojiView(e, messageLook.emojiSize)).getOrElse(new TextView {
        content @= r.emoji
        font.size @= messageLook.emojiPoints
      })
    private val count = new TextView {
      content @= r.count.toString
      font.size @= messageLook.countPoints
      font.weight @= (if (r.mine) FontWeight.SemiBold else FontWeight.Normal)
      color := (if (r.mine) Theme.accentText() else Theme.muted())
    }
    private val line = Row(messageLook.gap, middle = true)(glyph, count)
    size.width := line.size.width() + messageLook.pillPad * 2.0
    size.height @= messageLook.pillHeight
    radius @= messageLook.pillHeight / 2.0
    borderWidth @= 1.0
    borderColor := (if (r.mine) Theme.accent() else Theme.border())
    backgroundColor := (if (r.mine) Theme.accent().withAlpha(0.18) else if (event.pointer.over()) Theme.controlLit()
      else Theme.control())
    tooltip @= r.who.mkString(", ")
    semantics @= everyui.component.types.Semantics.button(r.emoji + " " + r.count.toString)
    // (still drawn as it is while reactions cannot be added: who reacted shows, and a press says why it is refused)
    disabled := refusal().nonEmpty
    cursor := (if (refusal().nonEmpty) "default" else "pointer")
    line.position.left @= messageLook.pillPad
    line.position.middle := size.middle()
    children += line
    event.click.attach { e =>
      e.consume()
      pressed(() => react(r.emoji, !r.mine))
    }
  }
  // the "+" after them, for another
  private def adder(): Component = new Container {
    private val glyph = new everyui.component.MaterialIconView(everyui.font.MaterialIcon.AddReaction,
      messageLook.adderGlyph)
    glyph.color := Theme.muted()
    size.width @= messageLook.pillHeight + messageLook.pillPad
    size.height @= messageLook.pillHeight
    radius @= messageLook.pillHeight / 2.0
    borderWidth @= 1.0
    borderColor := Theme.border()
    backgroundColor := (if (event.pointer.over()) Theme.controlLit() else everyui.Color.Clear)
    tooltip := MessageAction.refusedSaid(everyui.emoji.EmojiWords.addReaction, refusal())
    semantics := everyui.component.types.Semantics.button(
      MessageAction.refusedSaid(everyui.emoji.EmojiWords.addReaction, refusal()))
    // out of use while reactions cannot be added: faint, as a control out of use is (`Theme.dim`), said so
    opacity := (if (refusal().nonEmpty) Theme.dim().of(Theme.dim().disabled, 0.38) else 1.0)
    disabled := refusal().nonEmpty
    cursor := (if (refusal().nonEmpty) "default" else "pointer")
    glyph.position.center := size.center()
    glyph.position.middle := size.middle()
    children += glyph
    private val self = this
    event.click.attach { e =>
      e.consume()
      pressed(() => addReaction(self))
    }
  }
  // on one line where they fit, else wrapped at the widest a bubble is
  private val reactedAcross: Val[Double] = own(Val(math.min(rowsLook.widest(width),
    reacted.children().foldLeft(0.0)((w, c) => w + c.size.width() + messageLook.gap))))
  reacted.size.width := reactedAcross()
  reacted.visible := reactionsShown()
  if (reactions) {
    follow(m.reactions, (_: Any) => pills())
    // (shown once the transcript shows them, made then)
    val reacts: Val[Boolean] = own(Val(reacting))
    reacts.attach(_ => pills())
    pills()
  }
  footer.visible := m.streaming() || m.meta().nonEmpty

  // ---- what it asks, and the app's actions: nothing made or bound for a message with neither ----

  // the edge and the wash, bound the first time it asks anything, and the words under the bubble, made the first time
  // it asks with some and kept, hidden, once it does not
  private var edged = false
  private var note: Option[Container] = None
  private var noteWords: Option[TextView] = None
  private def attend(a: Option[Attention]): Unit = {
    if (a.nonEmpty && !edged) {
      edged = true
      paint()
    }
    if (MessageView.label(a).nonEmpty && note.isEmpty && ownsUnder(MessageView.attentionItem)) noted()
    told(a)
  }
  // the words under the bubble as they stand, counting the highlights found where they are the default's, and whether
  // a press on them brings those into view
  private var jumps = false
  private def told(a: Option[Attention]): Unit = {
    val n = found.size
    val said = MessageView.label(a).map(w => MessageView.counted(w, n))
    jumps = said.nonEmpty && n > 0
    noteWords.foreach(_.content @= said.getOrElse(""))
    note.foreach { made =>
      made.visible @= said.nonEmpty
      made.focusable @= jumps
      made.cursor @= (if (jumps) "pointer" else "default")
      made.semantics @= (if (jumps) everyui.component.types.Semantics.button(said.get) else
        everyui.component.types.Semantics.Plain)
    }
  }
  private def noted(): Unit = {
    val glyph = new everyui.component.MaterialIconView(everyui.font.MaterialIcon.HelpOutline,
      messageLook.noteGlyph)
    glyph.color := Theme.warningText()
    val said = new TextView {
      direction @= TextDirection.Auto
      font.size @= messageLook.smallPoints
      font.weight @= FontWeight.SemiBold
      color := Theme.warningText()
      maxWidth := rowsLook.widest(width) - (messageLook.noteGlyph + messageLook.gap)
    }
    // pressed (a click, Enter, OK) while there are highlights to go to; the keys out of it as out of the actions
    val made = new Container {
      override def keysFor(e: KeyEvent): Option[() => Unit] = MessageView.this.keys.find(e, new MessageView.KeyCtx(MessageView.this, "attention"))
    }
    made.layout @= Some(everyui.layout.HorizontalLayout(messageLook.gap, true))
    made.children ++= List(glyph, said)
    made.radius @= messageLook.noteCorner
    made.backgroundColor := (if (made.focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
    made.event.click.attach { e =>
      if (jumps) {
        e.consume()
        jump()
      }
    }
    // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
    made.event.key.down.attach(e => made.keysFor(e).foreach(f => f()))
    val forward = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
    val back = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
    made.exitAction(forward, () => onwardFrom("attention"))
    // (down onto the answers under it, where it has some)
    made.exitAction(Key.ArrowDown, () => replyChips.headOption.orElse(out).foreach(_.focus()))
    out.foreach { o =>
      List(back, Key.ArrowUp).foreach(k => made.exitAction(k, () => o.focus()))
    }
    made.position.left := at(made.size.width())
    note = Some(made)
    noteWords = Some(said)
    children += made
    place()
  }

  // ---- the places under the bubble, in order: EveryUI's own and the app's ----

  // what each of the app's places under the bubble shows, made once, by its id
  private val appUnder: List[(String, Component)] = underItems.filterNot(MessageView.own).flatMap { item =>
    item.view(ctx).toList.map { c =>
      val forward = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
      val back = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
      c.position.left := at(c.size.width())
      c match {
        case k: Container =>
          k.exitAction(forward, () => onwardFrom(item.id))
          k.exitAction(back, () => backFrom(item.id))
          out.foreach(o => List(Key.ArrowUp, Key.ArrowDown).foreach(d => k.exitAction(d, () => o.focus())))
        case _ => ()
      }
      item.id -> c
    }
  }

  // what the place `item` under the bubble shows now, if anything
  private def shownUnder(item: StackItem[MessageCtx]): Option[Component] =
    if (item eq MessageView.attentionItem) note
    else if (item eq MessageView.repliesItem) replying
    else if (item eq MessageView.reactionsItem) Some(reacted)
    else if (item eq MessageView.metaItem) Some(footer)
    else if (item eq MessageView.actionsItem) acting
    else appUnder.find(_._1 == item.id).map(_._2)

  // the stops for the focus in the place `id` under the bubble, in order
  private def stopsOf(id: String): Vector[Component] = underItems.find(_.id == id) match {
    case Some(item) if item eq MessageView.attentionItem => jumper.toVector
    case Some(item) if item eq MessageView.repliesItem => replyChips
    case Some(item) if item eq MessageView.actionsItem => actionButtons
    case Some(item) if MessageView.own(item) => Vector.empty
    case Some(item) => appUnder.find(_._1 == item.id).map(p => Focus.candidates(p._2).toVector).getOrElse(Vector.empty)
    case None => Vector.empty
  }

  // the first stop of the first of `places` that has any (its last, `last`)
  private def stopIn(places: List[StackItem[MessageCtx]], last: Boolean): Option[Component] = {
    var found: Option[Component] = None
    var left = places
    while (found.isEmpty && left.nonEmpty) {
      val stops = stopsOf(left.head.id)
      found = if (last) stops.lastOption else stops.headOption
      left = left.tail
    }
    found
  }

  /** The first stop for the focus under the bubble, in the places' order: the forward arrow on the message goes to it. */
  private[chat] def firstStop: Option[Component] = stopIn(underItems, last = false)

  // the forward arrow out of the place `id`: onto the first stop after it, else on past the message (`onward`)
  private def onwardFrom(id: String): Unit = stopIn(underItems.dropWhile(_.id != id).drop(1), last = false) match {
    case Some(c) => c.focus()
    case None => onward()
  }

  // the back arrow out of the place `id`: onto the last stop before it, else back to the message (`out`)
  private def backFrom(id: String): Unit =
    stopIn(underItems.takeWhile(_.id != id).reverse, last = true).orElse(out).foreach(_.focus())

  // the room each place keeps before it and after it, as they always were (the app's: 4 before, none after)
  private def gapsOf(item: StackItem[MessageCtx]): (Double, Double) =
    if (item eq MessageView.attentionItem) (messageLook.gap, 0.0)
    else if (item eq MessageView.repliesItem) (messageLook.repliesGap, messageLook.endGap)
    else if (item eq MessageView.reactionsItem) (messageLook.gap, 0.0)
    else if (item eq MessageView.metaItem) (messageLook.metaGap, messageLook.endGap)
    else if (item eq MessageView.actionsItem) (messageLook.endGap, messageLook.endGap)
    else (messageLook.gap, 0.0)

  // each place under the bubble under the one before it (where that shows), and the view as tall as the last: bound
  // again as one of EveryUI's own is made
  private def place(): Unit = {
    var above: () => Double = () => bubble.position.top() + bubble.size.height()
    underItems.foreach { item =>
      shownUnder(item).foreach { c =>
        val (before, after) = gapsOf(item)
        val prev = above
        c.position.top := prev() + before
        above = () => if (c.visible()) c.position.top() + c.size.height() + after else prev()
      }
    }
    val end = above
    size.height := end()
  }

  // ---- its answers (ChatEntry.Message.replies): nothing made or bound for a message with none ----

  // the chips under the bubble, made while it has some, and made again (they alone) as they change
  private var replying: Option[QuickReplies] = None
  private def replied(list: List[QuickReply]): Unit =
    if ((list.nonEmpty || replying.nonEmpty) && ownsUnder(MessageView.repliesItem)) {
      // (the focus on one of them going, back to `out`: something must keep it, on a remote above all)
      val held = replying.exists(_.holdsFocus)
      replying.foreach { r =>
        children -= r
        r.dispose()
      }
      replying = if (list.isEmpty) None else Some(answersFor(list))
      replying.foreach(r => children += r)
      place()
      if (held) out.foreach(_.focus())
    }
  private def answersFor(list: List[QuickReply]): QuickReplies = {
    val r = new QuickReplies(m, list, rowsLook.widest(width),
      back = () => backFrom("replies"),
      forward = () => onwardFrom("replies"),
      up = () => out.foreach(_.focus()),
      down = () => actionButtons.headOption.orElse(out).foreach(_.focus()),
      out = () => out.foreach(_.focus()), keys = ctx.transcript.map(_.replyKeys).getOrElse(QuickReplies.keys))
    r.position.left := at(r.size.width())
    r
  }
  /** Its answers' chips, group after group, while it has some. */
  private[chat] def replyChips: Vector[QuickReplyChip] = replying.map(_.all).getOrElse(Vector.empty)
  /** Its answers under the bubble, while it has some. */
  private[chat] def quickReplies: Option[QuickReplies] = replying
  // (said as it comes to ask while it shows, not as it is drawn asking)
  private def heard(a: Option[Attention]): Unit = {
    attend(a)
    a match {
      case Some(Attention.Asking(_)) => announce(m.author.name + ", " + Attention.said(a))
      case _ => ()
    }
  }
  /** The words under the bubble saying what it asks, where they have been made. */
  private[chat] def asking: Option[Container] = note
  /** The words under the bubble, where a press on them brings its highlights into view. */
  /** The keys its parts answer to (`MessageView.keys`): its transcript's (`Transcript.messageKeys`), else every
    * message's. */
  def keys: Keys[MessageView.KeyCtx] = ctx.transcript.map(_.messageKeys).getOrElse(MessageView.keys)
  // back to the transcript, where it is in one
  private[chat] def leave(): Unit = out.foreach(_.focus())
  private[chat] def hasOut: Boolean = out.nonEmpty
  private[chat] def jumpable: Boolean = jumps

  private[chat] def jumper: Option[Container] = note.filter(_ => jumps)

  // the bubble's fill and edge as `tone` gives them, bound again as what it asks or where it goes is first made, to
  // follow both: EveryUI's own tone fills alone until then, as it always has
  private def paint(): Unit = {
    bubble.backgroundColor := tone(m).fill
    // (an edge drawn inside the box: the words stay where they are)
    bubble.borderWidth := tone(m).edgeWidth
    bubble.borderColor := tone(m).edge
  }
  if (tone eq MessageView.toneOf) bubble.backgroundColor := tone(m).fill else paint()

  // ---- what is over its words: where it goes or came from, and the app's ----

  // what each of the app's places over the words shows, made once, by its id
  private val appOver: List[(String, Component)] = overItems.filterNot(MessageView.own).flatMap { item =>
    item.view(ctx).toList.map { c =>
      bubble.children += c
      item.id -> c
    }
  }

  // the line over its words ("To everyui", the other party's face), made the first time it has a direction and kept,
  // hidden, once it has none
  private var heading: Option[Container] = None
  private def direct(d: Option[MessageDirection]): Unit =
    if (d.nonEmpty && heading.isEmpty && ownsOver(MessageView.directionItem)) {
      val arrow = new everyui.component.MaterialIconView(everyui.font.MaterialIcon.Redo,
        messageLook.arrowGlyph)
      arrow.icon := MessageView.arrowOf(m.direction())
      arrow.color := m.direction().map(MessageView.toneText).getOrElse(Theme.muted())
      val face = new Avatar(m.direction().map(MessageDirection.faceOf).getOrElse(m.author),
        messageLook.faceSize)
      face.statusDot @= false
      val said = new TextView {
        content := m.direction().map(MessageDirection.shown).getOrElse("")
        direction @= TextDirection.Auto
        font.size @= messageLook.smallPoints
        font.weight @= FontWeight.SemiBold
        color := m.direction().map(MessageView.toneText).getOrElse(Theme.muted())
        maxWidth := rowsLook.widest(width) - rowsLook.padX * 2.0 - messageLook.directionRoom
      }
      val line = Row(messageLook.directionGap, middle = true)(arrow, face, said)
      line.visible := m.direction().nonEmpty
      heading = Some(line)
      bubble.children += line
      overPlace()
      paint()
    }
  // (a change of direction may join it to its neighbours or part it from them: the transcript groups them again)
  private def turned(d: Option[MessageDirection]): Unit = {
    direct(d)
    regroup()
  }
  /** The line over its words saying where it goes or came from, where it has been made. */
  private[chat] def directed: Option[Container] = heading

  // what the place `item` over the words shows now, if anything
  private def shownOver(item: StackItem[MessageCtx]): Option[Component] =
    if (item eq MessageView.directionItem) heading else appOver.find(_._1 == item.id).map(_._2)

  // each place over the words at the bubble's start, under the one before it (where that shows), the words under the
  // last, and the bubble as wide as the widest and as tall as all of them: bound once there is any
  private def overPlace(): Unit = {
    val shown = overItems.flatMap(i => shownOver(i).toList)
    var below: () => Double = () => rowsLook.padY
    shown.foreach { c =>
      val prev = below
      c.position.left := ListRow.along(rowsLook.padX, c.size.width(), bubble.size.width())
      c.position.top := prev()
      below = () => if (c.visible()) c.position.top() + c.size.height() + messageLook.gap else prev()
    }
    val under = below
    words.position.top := under()
    bubble.size.width := math.max(rowsLook.padX * 2.0 + messageLook.least,
      shown.foldLeft(words.size.width())((w, c) => if (c.visible()) math.max(w, c.size.width()) else w) +
        rowsLook.padX * 2.0)
    bubble.size.height := words.size.height() + under() + rowsLook.padY
  }

  // ---- its highlights: nothing made or bound for a message with none ----

  // whether its highlights are marked in its words (a transcript's "highlights" decorator turns it on)
  private var highlighting = highlighted

  // the Markdown its words are drawn in, which marks them, wherever the render put it (`MessageWords`): words drawn
  // otherwise mark none
  private def markdown: Option[everyui.markdown.MarkdownView] = MessageWords.markdownOf(words)
  private def mark(list: Vector[MessageHighlight]): Unit = markdown.foreach { v =>
    val now = list.map(_.passage)
    if (v.passages() != now) v.passages @= now
  }
  // the highlights found in its words, by their index, once there are any
  private def found: Vector[Int] = if (!highlighting || !m.highlightsKept) Vector.empty
    else markdown.map(_.passagesFound().zipWithIndex.collect { case (true, i) => i }).getOrElse(Vector.empty)
  // the one last brought into view
  private var shown = -1

  /** The next of its highlights found brought into view, from the first after the last, and said. */
  private[chat] def jump(): Unit = markdown.foreach { v =>
    val all = found
    if (all.nonEmpty) {
      shown = all.find(_ > shown).getOrElse(all.head)
      v.passageAt(shown).foreach(reveal)
      m.highlightsNow.lift(shown).foreach(h => announce(h.said))
    }
  }

  /** Its highlights marked in its words from now on (`highlighted`), as the transcript's "highlights" decorator does. */
  private[chat] def highlight(): Unit = if (!highlighting) {
    highlighting = true
    watch()
  }

  // the app's actions under the rest, made while it has some, and made again as they change
  private var acting: Option[Container] = None
  private def acts(list: List[MessageAction]): Unit = if (ownsUnder(MessageView.actionsItem)) {
    // (the focus on one going, back to `out`: an action that took itself away, Ignore)
    val held = acting.exists(r => Focus.focused().exists(f => Focus.within(f, r)))
    acting.foreach { r =>
      children -= r
      r.dispose()
    }
    val was = acting.nonEmpty
    acting = if (list.isEmpty) None else Some(actionRow(list))
    acting.foreach(r => children += r)
    if (acting.nonEmpty || was) place()
    if (held) out.foreach(_.focus())
  }
  private def actionRow(list: List[MessageAction]): Container = {
    val forward = if (Direction.rtl()) Key.ArrowLeft else Key.ArrowRight
    val back = if (Direction.rtl()) Key.ArrowRight else Key.ArrowLeft
    val buttons = list.map { a =>
      val b = new Button(a.said, () => {
        a.action()
        if (a.done.nonEmpty) announce(a.done)
      }, ButtonStyle.Text, Some(a.icon), messageLook.smallPoints) {
        override def keysFor(e: KeyEvent): Option[() => Unit] =
          MessageView.this.keys.find(e, new MessageView.KeyCtx(MessageView.this, "actions"))
      }
      // its words as they read, following the language where they are given as words to read again
      b.label := a.said
      b
    }.toVector
    buttons.zipWithIndex.foreach { case (b, i) =>
      out.foreach { o =>
        // (the list itself, not the nearest of what it holds; up onto the answers over them, where it has some)
        b.exitAction(Key.ArrowUp, () => replying.flatMap(_.bottom).getOrElse(o).focus())
        b.exitAction(Key.ArrowDown, () => o.focus())
      }
      if (i > 0) b.exitFocus(back, buttons(i - 1))
      else out.foreach(_ => b.exitAction(back, () => backFrom("actions")))
      if (i < buttons.length - 1) b.exitFocus(forward, buttons(i + 1))
      else b.exitAction(forward, () => onwardFrom("actions"))
    }
    val row = Row(messageLook.gap, middle = true)()
    row.children ++= buttons
    // the glyph of the first in line with the bubble's edge, the buttons' padding past it
    val pad = (if (m.self) 1.0 else -1.0) * (if (Direction.rtl()) -1.0 else 1.0) * messageLook.smallPoints * 1.1
    row.position.left := at(row.size.width()) + pad
    row
  }
  /** The app's actions under the bubble, in order, while it has some. */
  private[chat] def actionButtons: Vector[Component] = acting.map(_.children().toVector).getOrElse(Vector.empty)

  // whether it is drawn as on a phone: the avatar small beside the name, the bubble the width less the margins
  private val narrow: Val[Boolean] = own(Val(width < Transcript.narrow))
  // whether the small avatar shares the header's line
  private val faceInLine: Val[Boolean] = own(Val(narrow() && !m.self && leads))

  // along the row: the start edge, past the avatar where it has its own room, for everybody else's; the end edge for
  // one's own
  private def at(length: Double): Double =
    if (m.self) ListRow.along(width - rowsLook.side - length, length, width)
    else ListRow.along(rowsLook.indent(width), length, width)

  // the header's line: as tall as the small avatar where it is in it
  private val lineHeight: Val[Double] = own(Val(if (faceInLine()) math.max(header.size.height(), rowsLook.smallAvatar)
    else header.size.height()))
  private val headerHeight: Val[Double] = own(Val(if (leads) lineHeight() + messageLook.headerUnder else 0.0))
  header.position.left := (if (!faceInLine()) at(header.size.width())
    else ListRow.along(rowsLook.side + rowsLook.smallAvatar + rowsLook.smallGap, header.size.width(), width))
  header.position.top := top + (lineHeight() - header.size.height()) / 2.0
  bubble.position.left := at(bubble.size.width())
  bubble.position.top := top + headerHeight()
  footer.position.left := at(footer.size.width())
  reacted.position.left := at(reacted.size.width())

  // the avatar, where the message leads its group: large in its own room, or small beside the name on a phone, made
  // again as the width crosses from one to the other
  private var face: Option[Avatar] = None
  private def faced(small: Boolean): Unit = if (!m.self && leads) {
    face.foreach { f =>
      children -= f
      f.dispose()
    }
    val d = if (small) rowsLook.smallAvatar else rowsLook.avatar
    val made = new Avatar(m.author, d)
    made.position.left := ListRow.along(rowsLook.side, d, width)
    made.position.top := (if (small) top + (lineHeight() - d) / 2.0 else top)
    MessageView.pressable(made, pressAuthor, answers)
    children += made
    face = Some(made)
  }
  faced(narrow())
  narrow.attach(small => faced(small))
  name.foreach(n => MessageView.pressable(n, pressAuthor, answers))
  size.width := width
  children ++= List(header, bubble) ++ (if (reactions) List(reacted) else Nil) ++
    (if (ownsUnder(MessageView.metaItem)) List(footer) else Nil)
  if (appOver.nonEmpty) overPlace()
  place()
  // (after the rest: the actions come last to the focus too)
  attend(m.attentionNow)
  replied(m.repliesNow)
  acts(m.actionsNow)
  direct(m.directionNow)
  if (appUnder.nonEmpty) children ++= appUnder.map(_._2)
  // what it asks and its actions followed once the app has made them (`ChatEntry.Message.attention`, `actions`):
  // until then nothing listens for them
  private var hearing = false
  private var acted = false
  private var marking = false
  private var going = false
  private var answering = false
  // its words scrambled in where the app asked (`ChatEntry.Message.reveal`): by the first view to draw them once it
  // has, the cue then spent, so a view made for the message again shows them as they are
  private var cued = false
  private val scrambles: () => Unit = () => if (!takenApart) everyui.motion.Reveal.scrambleOnce(words, m.reveal)
  private def watch(): Unit = {
    if (!marking && highlighting && m.highlightsKept) {
      marking = true
      follow(m.highlights, mark)
      mark(m.highlightsNow)
      markdown.foreach(v => follow(v.passagesFound, (_: Vector[Boolean]) => told(m.attentionNow)))
      told(m.attentionNow)
      kept()
    }
    if (!hearing && m.attentionKept) {
      hearing = true
      follow(m.attention, heard)
      kept()
    }
    if (!acted && m.actionsKept) {
      acted = true
      follow(m.actions, acts)
    }
    if (!going && m.directionKept) {
      going = true
      follow(m.direction, turned)
      kept()
    }
    if (!answering && m.repliesKept) {
      answering = true
      follow(m.replies, replied)
    }
    if (!cued && m.revealKept) {
      cued = true
      val cue = m.reveal
      cue.heard = Some(scrambles)
      onDispose(() => if (cue.heard.exists(_ eq scrambles)) cue.heard = None)
      scrambles()
    }
  }
  private val watcher: () => Unit = () => watch()
  m.made = watcher :: m.made
  onDispose(() => m.made = m.made.filterNot(_ eq watcher))
  watch()

  override def kind: String = "MessageView(" + m.id + ")"
}

object MessageView {
  /** What a message's key commands act on: the message, and the part of it with the focus (`from`): "attention" its
    * note over the words, "actions" one of its actions under them. */
  final class KeyCtx(val view: MessageView, val from: String)

  /** Every message's keys (`everyui.seam.Keys`), a transcript's following them (`Transcript.messageKeys`): Enter on its
    * note goes to what it points at, where it has highlights to go to ("message.jump"), and Escape or Back from the
    * note or an action goes back to the transcript ("message.out"; from an action always kept). */
  val keys: Keys[KeyCtx] = Keys[KeyCtx](
    new KeyCommand[KeyCtx]("message.jump", () => Words("keys.activate"), List(Chord("Enter")), c =>
      if (c.from == "attention" && c.view.jumpable) Some(() => c.view.jump()) else None),
    new KeyCommand[KeyCtx]("message.out", () => Words("keys.close"), Chord("Escape") :: Chord.back, c =>
      if (c.from == "actions" || c.view.hasOut) Some(() => c.view.leave()) else None))

  /** EveryUI's own places over a message's words and under its bubble, drawn by the view itself. */
  val directionItem: StackItem[MessageCtx] = StackItem("direction", (_: MessageCtx) => None, focusable = false)
  val attentionItem: StackItem[MessageCtx] = StackItem("attention", (_: MessageCtx) => None)
  val repliesItem: StackItem[MessageCtx] = StackItem("replies", (_: MessageCtx) => None)
  val reactionsItem: StackItem[MessageCtx] = StackItem("reactions", (_: MessageCtx) => None, focusable = false)
  val metaItem: StackItem[MessageCtx] = StackItem("meta", (_: MessageCtx) => None, focusable = false)
  val actionsItem: StackItem[MessageCtx] = StackItem("actions", (_: MessageCtx) => None)

  /** What goes over a message's words in its bubble, in order, for every transcript (a transcript's own, `over`,
    * follows it): where it goes or came from ("direction", `ChatEntry.Message.direction`). An app's place
    * (`StackItem`) shows what it gives for the message at the bubble's start, over the words. */
  val over: Stack[MessageCtx] = new Stack(List(directionItem))
  /** What goes under a message's bubble, in order, for every transcript (a transcript's own, `under`, follows it): the
    * words saying what it asks ("attention"), its answers ("replies"), its reactions ("reactions"), the app's line and
    * the spinner while it streams ("meta"), and the app's actions on it ("actions"). An app's place (`StackItem`) shows
    * what it gives for the message at the bubble's edge (the end edge under one's own, the start under everybody
    * else's), 4 under what is before it, and the forward arrow reaches it in its place in the order.
    * {{{
    *   MessageView.under.add(StackItem("waiting", ctx => waiting(ctx.entry.id).map(actionsRow)), before = "meta")
    * }}} */
  val under: Stack[MessageCtx] =
    new Stack(List(attentionItem, repliesItem, reactionsItem, metaItem, actionsItem))

  /** Whether `item` is one of EveryUI's own places. */
  def own(item: StackItem[MessageCtx]): Boolean = (item eq directionItem) || (item eq attentionItem) ||
    (item eq repliesItem) || (item eq reactionsItem) || (item eq metaItem) || (item eq actionsItem)

  /** How a bubble is drawn as it stands, by default (`Transcript.bubbleTone`): what it asks first (its edge and a wash
    * of the warning tone, `fillOf`), else where it goes or came from (a little of its direction's tone), else the
    * plain fill (`fill`). */
  val toneOf: ChatEntry.Message => BubbleTone = m => {
    val asked = if (m.attentionKept) m.attention() else None
    val going = if (m.directionKept) m.direction() else None
    if (asked.isEmpty && going.isEmpty) BubbleTone(fill(m.self))
    else BubbleTone(fillOf(m.self, asked, going), edgeOf(asked, going), edgeWidthOf(asked, going))
  }

  /** The words under a bubble that asks (`Attention.Asking`), where it has some. */
  def label(attention: Option[Attention]): Option[String] = attention match {
    case Some(Attention.Asking(label)) => label.filter(_.nonEmpty)
    case _ => None
  }

  /** `label` counting `n` highlights where there are several and it is the default's ("2 questions for you"); else as
    * it is, an app's own words being the app's. */
  def counted(label: String, n: Int): String =
    if (n >= 2 && label == ChatWords.questionForYou) ChatWords.questionsForYou(n) else label

  /** `c` pressed is `press`, the click kept from the row under it, and under the hand while it `answers`. */
  def pressable(c: Component, press: () => Unit, answers: => Boolean): Unit = {
    c.event.click.attach { e =>
      e.consume()
      if (answers) press()
    }
    // (the arrow where it does nothing: a click listened for alone gives the hand)
    c.cursor := (if (answers) "pointer" else "default")
  }

  /** How much of everybody else's bubble is drawn, 0 to 1: all of it (1, the default), or less where the app shows a
    * picture behind its conversations and wants it through their bubbles as through one's own, about 0.8 keeping the
    * words on them easy to read. It is the theme's `Theme.surfaceOpacity`, the same `Var` under the name a chat first
    * had it by, so the code blocks in a message follow it too (`MarkdownView.codeOver`, a little more opaque);
    * the words, and the tables in a message, are drawn as they are. */
  val othersOpacity: Var[Double] = Theme.surfaceOpacity

  object defaults {
    /** The sizes every message is drawn at (`MessageViewLook`): EveryUI's own under the app's tokens, followed as they
      * change, until the app gives its own. */
    val look: Policy[MessageViewLook] = new Policy(MessageViewLook.fromTokens)
  }

  /** How tall a reaction's pill is. */
  val pillHeight: Double = 24.0
  /** Space between the bubble (or the words under it) and its answers' chips (`ChatEntry.Message.replies`). */
  val repliesGap: Double = 6.0

  /** A bubble's colour: one's own a wash of the accent, everybody else's the control colour (`Theme.bubbleOpacity` of
    * it where the app gives one, else `othersOpacity`); the text colour reads on either, in a light theme and a dark
    * one. */
  def fill(self: Boolean): Color = if (self) Theme.accent().withAlpha(0.2) else {
    val c = Theme.control()
    val o = math.max(0.0, math.min(1.0, Theme.bubbleOpacity().getOrElse(othersOpacity())))
    if (o >= 1.0) c else c.withAlpha(c.alpha * o)
  }

  /** A bubble's colour as it asks something of the person (`Attention.Asking`): its own with a wash of the warning
    * tone, as opaque as it was; as it was otherwise. */
  def fillFor(self: Boolean, attention: Option[Attention]): Color = attention match {
    case Some(Attention.Asking(_)) =>
      val c = fill(self)
      c.blend(Theme.warning().withAlpha(c.alpha), 0.12)
    case _ => fill(self)
  }

  /** The edge of a bubble asking something of the person: the warning tone, dimmed once it is set aside; none on any
    * other, as before. */
  def edge(attention: Option[Attention]): Color = attention match {
    case Some(Attention.Asking(_)) => Theme.warning()
    case Some(Attention.SetAside) => Theme.warning().withAlpha(0.4)
    case None => Color.Clear
  }
  def edgeWidth(attention: Option[Attention]): Double = attention match {
    case Some(Attention.Asking(_)) => 1.5
    case Some(Attention.SetAside) => 1.0
    case None => 0.0
  }

  /** How large the other party's face is in the line over a directed message's words. */
  val faceSize: Double = 16.0

  /** The tone of a message sent elsewhere (the accent) or come from elsewhere (the theme's info): its edge, and a
    * little of it in its bubble. */
  def tone(direction: MessageDirection): Color = direction match {
    case MessageDirection.To(_, _) => Theme.accent()
    case MessageDirection.From(_, _) => Theme.info()
  }
  /** The tone's words, which read on a bubble in a light theme and a dark one. */
  def toneText(direction: MessageDirection): Color = direction match {
    case MessageDirection.To(_, _) => Theme.accentText()
    case MessageDirection.From(_, _) => Theme.infoText()
  }
  /** The arrow before the words: out (↪) for one sent elsewhere, back (↩) for one come from elsewhere. */
  def arrowOf(direction: Option[MessageDirection]): everyui.font.MaterialIcon = direction match {
    case Some(MessageDirection.From(_, _)) => everyui.font.MaterialIcon.Undo
    case _ => everyui.font.MaterialIcon.Redo
  }

  /** A bubble's colour as it asks (`fillFor`), else with a little of its direction's tone, as opaque as it was. */
  def fillOf(self: Boolean, attention: Option[Attention], direction: Option[MessageDirection]): Color =
    (attention, direction) match {
      case (Some(Attention.Asking(_)), _) | (_, None) => fillFor(self, attention)
      case (_, Some(d)) =>
        val c = fill(self)
        c.blend(tone(d).withAlpha(c.alpha), 0.1)
    }
  /** A bubble's edge: what it asks first (`edge`), else its direction's tone, muted. */
  def edgeOf(attention: Option[Attention], direction: Option[MessageDirection]): Color =
    if (attention.nonEmpty) edge(attention) else direction.map(d => tone(d).withAlpha(0.55)).getOrElse(Color.Clear)
  def edgeWidthOf(attention: Option[Attention], direction: Option[MessageDirection]): Double =
    if (attention.nonEmpty) edgeWidth(attention) else if (direction.nonEmpty) 1.0 else 0.0
}
