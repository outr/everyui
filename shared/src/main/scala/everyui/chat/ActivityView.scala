package everyui.chat

import everyui.component.{Component, Container, MaterialIconView, RichText, Row, TextView}
import everyui.component.types.{FontWeight, Semantics, TextDirection, WhiteSpace}
import everyui.font.MaterialIcon
import everyui.kit.{BusyRing, Spinner}
import everyui.list.ListRow
import everyui.markdown.MarkdownLine
import everyui.render.Platform
import everyui.seam.Policy
import everyui.text.TextRun
import everyui.theme.Theme
import everyui.tooltip.Tooltip
import reactify.*

/** A tool call in the transcript, `width` wide: one line in a quiet box (a spinner while it runs, a tick or a cross once
  * it has, what it does, and a chevron where there is more), which a click (or Enter, from the transcript) opens onto
  * its details. `details` hands over what the entry's `details` made, the first time it is opened: the transcript keeps
  * it, so it is not made again (unless `Transcript.evictAfter` lets it go a while after its row is scrolled away),
  * and takes it back (`release`) before this is taken apart. Their words are selectable, whoever made them, and a drag
  * that selects some opens or closes nothing.
  *
  * Where the entry has a `lead`, it goes first in place of the status mark: somebody's avatar, a ring turning around it
  * while the call runs (`Avatar.busy`), or an icon with a spinner on its corner while it runs; once it has, a tick or a
  * cross on the corner. A `body` goes under the summary, drawn by `render` (the transcript's way with a message's
  * words), selectable, cut to `lines` lines and shown whole while the line is open. With neither, it is the line
  * alone.
  *
  * The summary is inline Markdown (`MarkdownLine`): code spans in the code face on their wash, bold and slanted words,
  * a link as its words. Too long for the line, it wraps within the card, the card as wide as it may be (words wrap by
  * default); with `oneLine` it is cut with an ellipsis instead (inside a code span's wash where the cut falls in one),
  * and its words are shown whole in a tip as the pointer rests on it or while `cursorOn` holds, where the aside has no
  * hint to show.
  *
  * An `aside` (inline Markdown too) follows the summary on its line, muted and a little smaller, its feet level with
  * the summary's, where both fit in the room the line has; else it goes on a line of its own under the summary at its
  * start edge, wrapped within the room where even it alone is too long, never cut. Its `asideHint` is a tip as the
  * pointer rests on it or while `cursorOn` holds (the transcript's cursor brought to the call by the keys). An empty
  * aside takes no room.
  *
  * The card is drawn as see-through as the theme's surfaces are (`ActivityView.fill`, `Theme.surfaceOpacity`), as a
  * bubble is, and the code blocks in its body as on that ground; its quiet words are kept reading on it
  * (`ActivityView.quiet`). */
class ActivityView(a: ChatEntry.Activity, width: => Double, details: () => Option[Component],
                   render: (Val[String], Val[Double]) => Component = MessageMarkdown.render,
                   lines: => Int = 3, cursorOn: => Boolean = false, oneLine: => Boolean = false) extends Container {
  // the sizes it is drawn at, and the room of the transcript it is in (`ActivityView.defaults.look`), read as made
  private val activityLook: ActivityViewLook = ActivityView.defaults.look()
  private def rowsLook: TranscriptLook = activityLook.rows
  private val widest: Val[Double] = own(Val(rowsLook.widest(width)))
  private val running: Val[Boolean] = own(Val(a.status() == ActivityStatus.Running))

  private val spinner: Spinner = new Spinner(activityLook.spinner, () => Theme.accent())
  spinner.visible := a.status() == ActivityStatus.Running
  private val glyph: MaterialIconView = new MaterialIconView(MaterialIcon.CheckCircle, activityLook.mark)
  glyph.icon := ActivityView.mark(a.status())
  glyph.color := ActivityView.tint(a.status())
  glyph.visible := a.status() != ActivityStatus.Running
  private val status: Container = new Container {
    size.width @= activityLook.mark
    size.height @= activityLook.mark
    children ++= List(spinner, glyph)
  }
  // (out of the line while a lead stands in its place, kept to be put back, and taken apart with the view whether it
  // is in the line then or not: disposed only while a lead stood, one left out as the lead came and went was kept)
  ownView(Component.heldAside(status))
  spinner.position.left @= (activityLook.mark - activityLook.spinner) / 2.0
  spinner.position.top @= (activityLook.mark - activityLook.spinner) / 2.0

  // what leads the line in place of the status mark, where the entry has a lead
  private val leading: Var[Option[Component]] = own(Var(None))
  private val markWidth: Val[Double] = own(Val(if (leading().isEmpty) activityLook.mark else activityLook.room))

  // the summary's words, inline Markdown (`MarkdownLine`), and their room on the line; measured whole, on one line and
  // out of sight: words that fit are as wide as they are, and the card with them; words that do not are as wide as the
  // room, wrapped within it (the card as wide as it may be, rather than following its words as they wrap, narrower
  // each time), or, `oneLine`, cut to it with an ellipsis and shown whole in a tip
  private val summaryRuns: Val[List[TextRun]] = own(Val(MarkdownLine.runs(a.summary(), activityLook.summaryPoints)))
  private val summaryRoom: Val[Double] =
    own(Val(math.max(20.0, widest() - rowsLook.padX * 2.0 - markWidth() - activityLook.gap * 2.0 -
      (if (a.opens) activityLook.chevron else 0.0))))
  private val wholeSummary: RichText = new RichText {
    whiteSpace @= WhiteSpace.NoWrap
    direction @= TextDirection.Auto
    font.size @= activityLook.summaryPoints
    runs := summaryRuns()
  }
  private val measuring: Container = new Container {
    size.width @= 0.0
    size.height @= 0.0
    visible @= false
    children += wholeSummary
  }
  private val summary: RichText = new RichText {
    direction @= TextDirection.Auto
    font.size @= activityLook.summaryPoints
    wrapAnywhere @= true
    whiteSpace := (if (oneLine || ActivityView.spared(wholeSummary.size.width()) <= summaryRoom() + 0.5)
      WhiteSpace.NoWrap else WhiteSpace.Normal)
    runs := (if (!oneLine) summaryRuns()
      else MarkdownLine.fit(wholeSummary, summaryRuns(), wholeSummary.size.width(), summaryRoom() - 1.0))
    size.width := math.min(ActivityView.spared(wholeSummary.size.width()), summaryRoom())
  }
  // whether the summary is cut short (`MarkdownLine.fit` gives the runs back as they were where they fit)
  private def summaryCut: Boolean = !(summary.runs() eq summaryRuns())

  // the aside (`ChatEntry.Activity.aside`), inline Markdown measured whole as the summary is: after the summary on its
  // line where both fit in the room, else on a line of its own under it, wrapped within the room where even it alone
  // does not fit; an empty one takes no room, the summary alone where it was
  private val hasAside: Val[Boolean] = own(Val(a.aside().nonEmpty))
  private val asideRuns: Val[List[TextRun]] = own(Val(MarkdownLine.runs(a.aside(), activityLook.asidePoints)))
  private val wholeAside: RichText = new RichText {
    whiteSpace @= WhiteSpace.NoWrap
    direction @= TextDirection.Auto
    font.size @= activityLook.asidePoints
    runs := asideRuns()
  }
  measuring.children += wholeAside
  // laid out while hidden once the aside changes (a running call's time, each second): measured again where it is,
  // rather than laid out afresh for each read and dropped again; a call whose aside holds still keeps no layout for it
  asideRuns.attach(_ => if (!measuring.laidOutHidden()) measuring.laidOutHidden @= true)
  private val together: Val[Boolean] = own(Val(hasAside() && ActivityView.spared(wholeSummary.size.width()) +
    activityLook.asideGap + ActivityView.spared(wholeAside.size.width()) <= summaryRoom() + 0.5))
  private val aside: RichText = new RichText {
    direction @= TextDirection.Auto
    font.size @= activityLook.asidePoints
    color := ActivityView.quiet()
    visible := hasAside()
    wrapAnywhere @= true
    whiteSpace := (if (wholeAside.size.width() > summaryRoom() + 0.5) WhiteSpace.Normal else WhiteSpace.NoWrap)
    runs := asideRuns()
    size.width := (if (hasAside()) math.min(ActivityView.spared(wholeAside.size.width()), summaryRoom()) else 0.0)
  }
  // the summary and its aside, in reading order: side by side on one line, their feet level, or one under the other
  // at the start edge
  private val heading: Container = new Container {
    size.width := (if (!hasAside()) summary.size.width()
      else if (together()) summary.size.width() + activityLook.asideGap + aside.size.width()
      else math.max(summary.size.width(), aside.size.width()))
    size.height := (if (!hasAside()) summary.size.height()
      else if (together()) math.max(summary.size.height(), aside.size.height())
      else summary.size.height() + activityLook.asideUnder + aside.size.height())
    children ++= List(summary, aside)
  }
  summary.position.left := ListRow.along(0.0, summary.size.width(), heading.size.width())
  summary.position.top := (if (together()) math.max(0.0, aside.size.height() - summary.size.height()) else 0.0)
  aside.position.left := ListRow.along(if (together()) summary.size.width() + activityLook.asideGap else 0.0,
    aside.size.width(), heading.size.width())
  aside.position.top := (if (together()) math.max(0.0, summary.size.height() - aside.size.height())
    else summary.size.height() + activityLook.asideUnder)

  // the aside's hint as a tip: the pointer resting on the aside, or the keys bringing the transcript's cursor to the
  // call (`cursorOn`) where the focus shows tips (`Tooltip.onFocus`); a summary cut short shows its words whole in one
  // the same ways (as the keys bring the cursor, where there is no aside's hint to show)
  private val hint: () => Option[String] = () => Some(a.asideHint()).filter(h => h.nonEmpty && hasAside())
  private val whole: () => Option[String] = () => if (summaryCut) Some(MarkdownLine.plain(summaryRuns())) else None
  private def unhint(): Unit =
    List(aside, summary).foreach(t => if (Tooltip.shownFor.exists(_ eq t)) Tooltip.hideFor(t))
  aside.event.pointer.enter.attach(e => if (!e.finger && hint().nonEmpty) Tooltip.askFor(aside, hint))
  aside.event.pointer.leave.attach(_ => Tooltip.hideFor(aside))
  aside.event.pointer.down.attach(_ => unhint())
  // (the summary heard by the pointer once it is first cut short, so a call that never is costs nothing for it)
  private var tipped = false
  private def tipWhenCut(): Unit = if (!tipped && summaryCut) {
    tipped = true
    summary.event.pointer.enter.attach(e => if (!e.finger && whole().nonEmpty) Tooltip.askFor(summary, whole))
    summary.event.pointer.leave.attach(_ => Tooltip.hideFor(summary))
    summary.event.pointer.down.attach(_ => unhint())
  }
  summary.runs.attach(_ => tipWhenCut())
  tipWhenCut()
  // what the keys bringing the cursor to the call show: the aside's hint (1), else the summary whole where it is cut
  // short (2), else nothing (0)
  private val keyed: Val[Int] = own(Val(if (!cursorOn) 0 else if (hasAside() && a.asideHint().nonEmpty) 1
    else if (summaryCut) 2 else 0))
  keyed.attach { k =>
    unhint()
    if (k > 0 && Tooltip.onFocus()) {
      if (k == 1) Tooltip.askFor(aside, hint) else Tooltip.askFor(summary, whole)
    }
  }
  onDispose(() => unhint())

  private val chevron: MaterialIconView = new MaterialIconView(activityLook.expand, activityLook.chevron)
  chevron.icon := (if (a.expanded()) activityLook.collapse else activityLook.expand)
  chevron.color := Theme.muted()
  chevron.visible := a.opens
  chevron.size.width := (if (a.opens) activityLook.chevron else 0.0)
  private val line: Container = Row(activityLook.gap, middle = true)(status, heading, chevron)

  private def lead(l: ActivityLead): Unit = {
    val was = leading()
    val made = l match {
      case ActivityLead.Person(who) => Some(person(who))
      case ActivityLead.Icon(icon) => Some(symbol(icon))
      case _ => None
    }
    leading @= made
    line.children @= Vector(made.getOrElse(status), heading, chevron)
    was.foreach(_.dispose())
  }

  // somebody's face in the ring's room, the ring turning while it runs and the status on its corner once it has
  private def person(who: Participant): Component = {
    val face = new Avatar(who, activityLook.face)
    face.busy := running()
    // (the status's dot gives the corner to the activity's own mark once it has one, and is said all the same)
    face.statusDot := running()
    val inset = BusyRing.outset(activityLook.face)
    face.position.left @= inset
    face.position.top @= inset
    val corner = badge()
    corner.visible := !running()
    slot(face, corner)
  }

  // an icon, with a spinner on its corner while it runs and the status once it has
  private def symbol(icon: MaterialIcon): Component = {
    val view = new MaterialIconView(icon, activityLook.icon)
    view.color := Theme.muted()
    view.position.left @= (activityLook.room - activityLook.icon) / 2.0
    view.position.top @= (activityLook.room - activityLook.icon) / 2.0
    val turning = new Spinner(activityLook.badge - activityLook.badgeInset * 2.0, () => Theme.accent())
    turning.visible := running()
    turning.position.left @= activityLook.badgeInset
    turning.position.top @= activityLook.badgeInset
    slot(view, badge(turning))
  }

  // the status on a lead's corner (the end edge, at the bottom), cut out of what is under it by the box's colour
  private def badge(also: Component*): Container = {
    val mark = new MaterialIconView(MaterialIcon.CheckCircle, activityLook.badge - activityLook.badgeInset)
    mark.icon := ActivityView.mark(a.status())
    mark.color := ActivityView.tint(a.status())
    mark.visible := !running()
    mark.position.left @= activityLook.badgeInset / 2.0
    mark.position.top @= activityLook.badgeInset / 2.0
    new Container {
      size.width @= activityLook.badge
      size.height @= activityLook.badge
      radius @= activityLook.badge / 2.0
      backgroundColor := ActivityView.fill()
      semantics := Semantics.image(ActivityView.said(a.status()))
      children ++= (mark +: also)
    }
  }

  private def slot(main: Component, corner: Container): Container = {
    corner.position.left := ListRow.along(activityLook.room - activityLook.badge, activityLook.badge,
      activityLook.room)
    corner.position.top @= activityLook.room - activityLook.badge
    new Container {
      size.width @= activityLook.room
      size.height @= activityLook.room
      children ++= List(main, corner)
    }
  }

  // the body under the summary, made the first time there is one: its words, and one line drawn the same way, out of
  // sight, which says how tall a line is
  private val hasBody: Val[Boolean] = own(Val(a.body().nonEmpty))
  private val bodyWidest: Val[Double] =
    own(Val(math.max(1.0, widest() - rowsLook.padX * 2.0 - markWidth() - activityLook.gap)))
  private val bodyWidth: Var[Double] = own(Var(0.0))
  private val bodyHeight: Var[Double] = own(Var(0.0))
  private val lineHeight: Var[Double] = own(Var(0.0))
  // (out of the box while there is no body, and taken apart with this whether it is in it or not)
  private val clip: Container = ownView(Component.heldAside(new Container))
  private var words: Option[Component] = None
  private def write(): Unit = if (words.isEmpty && hasBody()) {
    val made = render(own(Val(a.body())), own(Val(bodyWidest())))
    // there to be read and copied, as a message's words are
    made.selectable @= true
    val one = render(own(Val("X")), own(Val(bodyWidest())))
    one.visible @= false
    clip.children ++= List(one, made)
    bodyWidth := made.size.width()
    bodyHeight := made.size.height()
    lineHeight := one.size.height()
    words = Some(made)
  }
  hasBody.attach(_ => write())
  write()

  private val cuts: Val[Boolean] = own(Val(hasBody() && lineHeight() > 0.0 &&
    bodyHeight() > lineHeight() * math.max(1, lines) + 0.5))
  cuts.attach(c => a.cut @= c)
  a.cut @= cuts()

  private val holder: Container = new Container
  private var shown: Option[Component] = None
  private val open: Val[Boolean] = own(Val(a.expanded() && a.opens))

  clip.size.width := bodyWidth()
  clip.size.height := (if (!hasBody()) 0.0 else if (open() || !cuts()) bodyHeight()
    else lineHeight() * math.max(1, lines))
  clip.size.width.attach(_ => clip.clipTo(clip.size.width(), clip.size.height()))
  clip.size.height.attach(_ => clip.clipTo(clip.size.width(), clip.size.height()))
  clip.clipTo(clip.size.width(), clip.size.height())
  // the line and the body under its summary
  private val inner: Val[Double] = own(Val(if (!hasBody()) line.size.height()
    else math.max(line.size.height(), heading.position.top() + heading.size.height() + activityLook.bodyGap +
      clip.size.height())))

  private val box: Container = new Container {
    size.width := (if (open()) widest() else math.min(widest(), math.max(line.size.width(),
      if (hasBody()) markWidth() + activityLook.gap + clip.size.width() else 0.0) + rowsLook.padX * 2.0))
    size.height := inner() + activityLook.padY * 2.0 + (if (open()) holder.size.height() + activityLook.gap else 0.0)
    radius @= activityLook.corner
    borderWidth @= 1.0
    borderColor := Theme.border()
    backgroundColor := ActivityView.fill()
    cursor := (if (a.opens) "pointer" else "")
    children := (if (hasBody()) Vector(line, clip, holder) else Vector(line, holder))
  }
  line.position.left := ListRow.along(rowsLook.padX, line.size.width(), box.size.width())
  line.position.top @= activityLook.padY
  clip.position.left := ListRow.along(rowsLook.padX + markWidth() + activityLook.gap, clip.size.width(),
    box.size.width())
  clip.position.top := activityLook.padY + heading.position.top() + heading.size.height() + activityLook.bodyGap
  holder.size.width := box.size.width() - rowsLook.padX * 2.0
  holder.position.left @= rowsLook.padX
  holder.position.top := inner() + activityLook.padY * 2.0
  holder.visible := open()
  // what an opened call shows is there to be read and copied, as its body is: where words are selected, a click in it
  // (a word's double click, a selection let go) leaves it open, and a drag from it onto the summary is no click
  // (a press is the innermost clickable thing's it lands on)
  holder.selectable @= true
  if (Platform.selectsText()) holder.event.click.attach(_.consume())
  holder.size.height := holder.children().headOption.map(_.size.height()).getOrElse(0.0)
  // what is wider than the box is cut at its edge
  holder.size.width.attach(_ => holder.clipTo(holder.size.width(), holder.size.height()))
  holder.size.height.attach(_ => holder.clipTo(holder.size.width(), holder.size.height()))
  // what was selected as the button went down: a drag that selected words in it, the body's or the details', is not a
  // click that opens or closes it, while a click on the summary with words left selected from before is
  private var selectedBefore = ""
  if (Platform.selectsText()) box.event.pointer.down.attach(_ => selectedBefore = Platform.selectedText())
  box.event.click.attach { e =>
    if (a.opens && !(Platform.selectsText() && box.node.holdsSelection() &&
      Platform.selectedText() != selectedBefore)) {
      e.consume()
      a.expanded @= !a.expanded()
    }
  }

  private def place(on: Boolean): Unit = if (on && shown.isEmpty) {
    shown = details()
    shown.foreach { c =>
      c.parent().foreach {
        case p: Container => p.children -= c
        case _ => ()
      }
      holder.children += c
    }
  }
  open.attach(on => place(on))
  place(open())

  follow(a.lead, lead)
  a.lead() match {
    case ActivityLead.Person(_) | ActivityLead.Icon(_) => lead(a.lead())
    case _ => ()
  }

  box.position.left := ListRow.along(rowsLook.indent(width), box.size.width(), width)
  box.position.top @= rowsLook.lineGap + activityLook.rowGap
  size.width := width
  size.height := box.size.height() + rowsLook.lineGap * 2.0 + activityLook.rowGap
  children ++= List(box, measuring)

  /** The details put back where the transcript keeps them, so taking this apart does not take them with it. */
  def release(): Unit = shown.foreach { c =>
    holder.children -= c
    shown = None
  }

  /** What leads the line in place of the status mark, where the entry has a lead. */
  def leadView: Option[Component] = leading()

  /** The body's words as drawn, where there is a body. */
  def bodyView: Option[Component] = words

  /** The summary's words as drawn, and the aside's after them (`ChatEntry.Activity.aside`). */
  def summaryView: RichText = summary
  def asideView: RichText = aside

  /** Whether the aside shows on the summary's line, rather than under it. */
  def asideBeside: Boolean = together()

  /** How tall the body shows: cut to `lines` lines, or whole. */
  def bodyShown: Double = clip.size.height()

  override def kind: String = "ActivityView(" + a.id + ")"
}

object ActivityView {
  /** How big a lead's avatar is, the room a lead takes (the avatar and its ring), an icon in it, and the status badge
    * on its corner. */
  val face: Double = 24.0
  val room: Double = face + BusyRing.outset(face) * 2.0
  val icon: Double = 20.0
  val badge: Double = 14.0

  /** The aside's font size (the summary's is 13), the room between it and the summary on one line, and between them
    * where it goes under. */
  val asideSize: Double = 11.5
  val asideGap: Double = 6.0
  val asideUnder: Double = 1.0

  object defaults {
    /** The sizes every tool call is drawn at (`ActivityViewLook`): EveryUI's own under the app's tokens, followed as
      * they change, until the app gives its own. */
    val look: Policy[ActivityViewLook] = new Policy(ActivityViewLook.fromTokens)
  }

  /** How wide words measured `whole` on one line are drawn: with a pixel to spare, as a message's are
    * (`MessageMarkdown`), since words with right-to-left letters are broken into lines at the width they are given on
    * the desktop (`RichFlow`), and a width read a hair narrow put their last word on a line of its own. */
  def spared(whole: Double): Double = if (whole <= 0.0) 0.0 else math.ceil(whole) + 1.0

  /** Input and output as plain text under small headings, wrapped to the width it is given (its parent's). Words
    * selected across them copy as the headings' paragraphs and the text's code blocks. */
  def textDetails(input: String, output: String): Component = {
    def heading(words: String): TextView = new TextView {
      content @= words
      font.size @= Theme.typeScale().size(Theme.typeScale().caption, 11.0)
      font.weight @= FontWeight.SemiBold
      color := quiet()
      // a copy across input and output says which is which
      copyAs @= "p"
    }
    def body(words: String): TextView = new TextView {
      content @= words
      font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.5)
      whiteSpace @= WhiteSpace.PreWrap
      direction @= TextDirection.Auto
      wrapAnywhere @= true
      color := Theme.text()
      copyAs @= "pre"
    }
    val in = body(input)
    val out = body(output)
    val column = everyui.component.Column(Theme.density().of(4.0))(heading(ChatWords.input), in,
      heading(ChatWords.output), out)
    val box = new Container {
      size.width := parent().map(_.size.width()).getOrElse(320.0)
      size.height := column.size.height()
      children += column
    }
    in.size.width := box.size.width()
    out.size.width := box.size.width()
    box
  }

  /** How a status is read out. */
  def said(status: ActivityStatus): String = status match {
    case ActivityStatus.Running => ChatWords.running
    case ActivityStatus.Succeeded => ChatWords.succeeded
    case ActivityStatus.Failed => ChatWords.failed
  }

  /** The mark for a status that has settled, and its colour: a tick in the success colour, or a cross in the danger
    * colour. */
  def mark(status: ActivityStatus): MaterialIcon =
    if (status == ActivityStatus.Failed) MaterialIcon.Error else MaterialIcon.CheckCircle
  def tint(status: ActivityStatus): everyui.Color =
    if (status == ActivityStatus.Failed) Theme.danger() else Theme.success()

  /** The card's colour, open or closed (and the badge's on a lead's corner, which is cut out of what is under it by
    * the card's colour): the theme's surface, as much of it drawn as the theme's surfaces are
    * (`Theme.surfaceOpacity`, as everybody else's bubble is), so a picture behind a conversation shows through a tool
    * call as through a message; whole, exactly the surface, while they are. The code blocks in its body find it as
    * the ground they are on and let a little less through (`MarkdownView.codeOver`). */
  def fill(): everyui.Color = {
    val c = Theme.surface()
    val o = math.max(0.0, math.min(1.0, Theme.surfaceOpacity()))
    if (o >= 1.0) c else c.withAlpha(c.alpha * o)
  }

  /** The quiet words on the card (the aside, and the headings of `textDetails`): the theme's muted colour while the
    * card is whole, exactly as before; where it lets a picture through, the muted colour taken towards the text
    * colour until it reads at 4.5 to 1 on the card over a white picture and over a black one, the worst there could
    * be (as far as the text colour, where even that falls short). */
  def quiet(): everyui.Color = {
    val m = Theme.muted()
    val ground = fill()
    if (ground.alpha >= 1.0) m
    else {
      val text = Theme.text()
      var out = m
      var t = 0.0
      while (t < 1.0 && !readsOn(out, ground)) {
        t = math.min(1.0, t + 0.05)
        out = m.blend(text, t)
      }
      out
    }
  }

  /** Whether `words` read at 4.5 to 1 on `ground` over a white picture and over a black one. */
  def readsOn(words: everyui.Color, ground: everyui.Color, floor: Double = 4.5): Boolean =
    List(everyui.Color.White, everyui.Color.Black).forall { behind =>
      everyui.access.Access.contrast(words, ground.withAlpha(1.0).blend(behind, 1.0 - ground.alpha)) >= floor
    }
}
