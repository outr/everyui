package everyui.markdown

import everyui.Color
import everyui.component.{Component, Container, Link, RichText, TextProbes}
import everyui.component.types.WhiteSpace
import everyui.event.Key
import everyui.layout.VerticalLayout
import everyui.menu.{Menu, MenuItem}
import everyui.text.TextRun
import everyui.theme.{FocusLook, Theme}
import everyui.tooltip.Tooltip
import reactify.*

/** A paragraph or a heading of a `MarkdownView`: its lines wrapped to `width`, a picture on a line of its own. New
  * words for it (`pieces`, as an answer streams in) are drawn in place while its lines and pictures stay as they
  * were. Where it holds links it takes the focus, and Enter (a remote's OK) follows its link, or offers its links in a
  * menu where it has several; a click or a tap on a link follows it where the platform draws links. What its links say
  * (a title, or the app's words: `Link.describe`) shows as the pointer rests on one and, in a `Tooltip`, as the keys
  * bring the focus to it where the focus shows tips, and beside each in its menu. Its words run the
  * way the view says (`MarkdownContext.direction`), and a word too long for a line (a URL, a path) is broken where it
  * must be. Passages are marked in its lines (`Markable`) unless it is not `markable` (raw HTML, shown as code). */
class ParagraphView(content: MdPieces, ctx: MarkdownContext, width: => Double, points: Double,
                    weight: Int = 400, markable: Boolean = true) extends Container with Markable {
  /** What it shows: its pieces, a growing paragraph's shared with the one before (`MdPieces`). */
  val pieces: Var[MdPieces] = own(Var(content))

  /** What it shows, as a `List`. */
  @deprecated("read `pieces`, which a growing paragraph shares, or set it", "0.1.80")
  def inlines: List[MdInline] = pieces().toList
  // its lines as runs, worked out once for each change of its words, the look of its runs or the mentions, for
  // everything that reads them (its lines, their measures, its links): as its words stream in, only the lines after
  // the last line break they had (`ParagraphRuns`)
  private val lineRuns = new ParagraphRuns(points, weight, ctx.breaks, MarkdownRuns.codeColor(ctx.style))
  private val parts: Val[Vector[MdPart]] = own(Val(lineRuns(pieces(), RunsLook.now(), ctx.mentions(),
    ctx.pressesMentions())))
  // its links, and the mentions a press on answers (`MarkdownContext.pressesMentions`), each once: worked out with its
  // lines (`build`), as they change with them, rather than by a value of their own
  private var linksNow: List[(String, String)] = Nil
  // whether it takes the focus, and shows it (`focusOn`), as it does from its first link
  private var focusMade = false
  // its lines' shape as last made: the picture each holds, none for words
  private var shape: Vector[Option[String]] = Vector.empty
  // where the view measures (`MarkdownContext.measures`): each line again on one line, out of sight, its width kept and
  // what measured it let go, in the probes the paragraph before it let go where it has (`MarkdownContext.shelf`)
  private lazy val probes: TextProbes = new TextProbes(this, ctx.shelf)
  // a probe for a line's runs, and one the paragraph before it let go made to measure as it would
  private val suited: RichText => Unit = p => {
    if (p.font.size.get != points) p.font.size @= points
    if (p.direction.get != ctx.direction) p.direction @= ctx.direction
  }
  private val probeOf: List[TextRun] => RichText = shown => new RichText {
    whiteSpace @= WhiteSpace.NoWrap
    font.size @= points
    direction @= ctx.direction
    wrapAnywhere @= true
    runs @= shown
  }
  private val pictures: Var[Boolean] = own(Var(false))

  /** How wide it would be drawn on its own: its widest line, or none where it holds a picture (which takes the
    * width) or the view does not measure, nor until each line's width has been read (`TextProbes`), where a line not
    * yet read is 0 wide for want of the read: a message's bubble sized by it was laid out at no width, its words read
    * there, and all of it again once they were. As its words change it is as wide as they were until they are read
    * again, or none where they are other lines. */
  val natural: Val[Option[Double]] = own(Val(
    if (!ctx.measures || pictures()) None else probes.widths().map(ParagraphView.widest)))
  /** How wide its last line is drawn, from its start edge, where that is known: it measures, holds no picture, its
    * last line's words fit on one line of its width (read, not wrapped) and run the page's way
    * (`everyui.i18n.Direction`), so the room after them is at the line's end. None otherwise. What a message's time at
    * its bubble's foot sits in the room of (`everyui.chat.MessageWords.lastLine`). */
  lazy val lastLine: Val[Option[Double]] = own(Val(
    if (!ctx.measures || pictures()) None
    else probes.widths().flatMap(_.lastOption).filter(w => w > 0.0 && w < size.width())
      .filter(_ => ParagraphView.runsThePageWay(ctx.direction, parts().lastOption.map(_.runs).getOrElse(Nil)))))
  private var lineCount = -1
  // the lines last measured
  private var lastLines: Vector[List[TextRun]] = Vector.empty
  // the passages marked in each line, once there have been some (`mark`): until then nothing is kept for them
  private var marks: Option[Var[Vector[Vector[MarkSpan]]]] = None

  size.width := width
  layout @= Some(VerticalLayout(0.0))
  radius @= Theme.shape().of(4.0)
  parts.attach(_ => build())
  // (its probes put in its children with its lines, in one change of them, rather than after them in a second)
  if (ctx.measures) probes.waits = true
  try build() finally if (ctx.measures) probes.waits = false
  if (ctx.measures) probes.placed()

  override def keepsKey(key: Key): Boolean = key == Key.Enter && linksNow.nonEmpty

  // what its links say (`tip`) shown as the keys bring the focus to it, where the focus shows tips: a
  // pointer resting on a link has the run's own
  private lazy val pointerOver: Val[Boolean] = event.pointer.over
  // the focus taken and shown once it has a link: made with the first, as a paragraph with none takes no focus, and
  // a paragraph of an answer (most have none) made nothing for it
  private def focusOn(): Unit = if (!focusMade) {
    focusMade = true
    focusable @= linksNow.nonEmpty
    backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
    event.key.down.attach(k => if (k.key == Key.Enter) openLinks())
    // (followed from the first link, before the focus asks)
    pointerOver
    focusShown.attach { on =>
      if (on && Tooltip.onFocus() && !pointerOver()) Tooltip.askFor(this, () => tip)
      else if (!on) Tooltip.hideFor(this)
    }
    onDispose(() => Tooltip.hideFor(this))
  }

  /** What its links say as the pointer rests on them (a Markdown link's title, or the app's words for it:
    * `Link.describe`), by `href`, for those that say something. */
  def titles: Map[String, String] = parts().flatMap(_.runs).filter(_.href.nonEmpty).map(Link.titled)
    .foldLeft(Map.empty[String, String])((out, r) =>
      if (r.title.isEmpty || out.contains(r.href)) out else out.updated(r.href, r.title))

  /** What the focus on it shows in a tip: its link's words where it has one, each link's words after its own where it
    * has several (those with none left out), and nothing where none say anything. */
  def tip: Option[String] = {
    val said = titles
    val all = linksNow.filter(l => said.contains(l._2))
    if (all.isEmpty) None
    else if (linksNow.size == 1) Some(said(all.head._2))
    else Some(all.map(l => (if (l._1.trim.isEmpty) "" else l._1.trim + ": ") + said(l._2)).mkString("; "))
  }

  /** Its link followed, or its links offered to choose from, each with what it says (`titles`) or its address. */
  def openLinks(): Unit = {
    val all = linksNow
    if (all.size == 1) ctx.press(all.head._2, this)
    else if (all.size > 1) {
      val said = titles
      Menu.below(this, all.map(l => MenuItem(if (l._1.trim.isEmpty) l._2 else l._1, () => ctx.press(l._2, this),
        detail = said.getOrElse(l._2, if (Link.appOwn(l._2)) "" else l._2))))
    }
  }

  /** Its lines kept where they are the same kind as they were (words where there were words, the same picture), their
    * words following `pieces` where they stand; the rest made, and those past the end taken apart: a line coming
    * into an answer as it streams makes that line alone. */
  private def build(): Unit = {
    val made = parts.get
    // its links, as they are now with its lines, and the focus taken with the first
    val found = ParagraphView.linksOf(pieces.get, made, ctx.pressesMentions())
    if (found != linksNow) {
      linksNow = found
      if (focusMade) focusable @= found.nonEmpty
      else if (found.nonEmpty) focusOn()
    }
    // (each line of words measured first, as it was by a value of its own heard before this)
    if (ctx.measures) measure(ParagraphView.wordsOf(made))
    var keep = 0
    while (keep < shape.size && keep < made.size && (made(keep).image match {
      case Some(p) => shape(keep).contains(p.src)
      case None => shape(keep).isEmpty
    })) keep += 1
    if (keep < shape.size || keep < made.size) {
      shape = made.map(_.image.map(_.src))
      pictures @= made.exists(_.image.nonEmpty)
      val old = children().filterNot(c => ctx.measures && probes.holds(c))
      val lines = old.take(keep) ++ (keep until made.size).map(i => made(i).image match {
        case Some(image) => new MarkdownImage(image, ctx, size.width())
        case None => line(i)
      })
      children @= (if (ctx.measures) lines ++ probes.held else lines)
      old.drop(keep).foreach(_.dispose())
    }
    restyle()
  }

  // each line's words measured on one line, as they would be drawn on their own: afresh where they are other lines; as
  // they stream in, in the probes measuring them already, only a line that changed measured again (`TextProbes.follow`)
  private def measure(lines: Vector[List[TextRun]]): Unit = {
    val was = lastLines
    // (lines added after those there were, as they were but the last, which may have grown, keep the widths read of
    // those until the new are read, as a line that grows does: an answer streaming a line at a time has nothing
    // forgotten)
    var kept = 0
    while (kept < was.size && kept < lines.size && lines(kept) == was(kept)) kept += 1
    val fresh = lines.size != lineCount && !(lineCount > 0 && lines.size > lineCount && kept >= lineCount - 1)
    lineCount = lines.size
    lastLines = lines
    // (nothing to read where each line is as it was, or read as at least as wide as matters and only grew)
    val cap = ctx.measuredTo()
    val read = probes.widths()
    var settled = !fresh && was.size == lines.size && read.exists(_.size == lines.size)
    var i = 0
    while (settled && i < lines.size) {
      settled = lines(i) == was(i) || (read.get(i) >= cap && ParagraphView.grew(was(i), lines(i)))
      i += 1
    }
    if (!settled) probes.follow(lines, probeOf, fresh, suited)
  }

  /** Its words are done changing (an answer went on past it): what measures them let go once read, for the next
    * paragraph to measure in (`TextProbes.settle`). */
  def settle(): Unit = if (ctx.measures) probes.settle()

  def markWords: Vector[String] = if (!markable) Vector.empty
    else parts().map(Passages.words)

  def mark(spans: Vector[Vector[MarkSpan]]): Unit = marks match {
    case Some(v) => if (v() != spans) v @= spans
    case None => if (spans.exists(_.nonEmpty)) {
      val v = own(Var(spans))
      marks = Some(v)
      // its lines given them, and again as they change
      v.attach(_ => restyle())
      restyle()
    }
  }

  // each line of words given its runs where they changed: a line that streamed on, the look of the runs, or the
  // passages marked in it
  private def restyle(): Unit = {
    val lines = children()
    var i = 0
    while (i < shape.size && i < lines.size) {
      lines(i) match {
        case r: RichText if shape(i).isEmpty =>
          val now = runsOf(i)
          val was = r.runs.get
          if (!(was eq now) && was != now) r.runs @= now
        case _ => ()
      }
      i += 1
    }
  }

  def markUnit(i: Int): Component = children().lift(i).getOrElse(this)

  // (its lines are the first of its children, what measures them after)
  def markText(i: Int): Option[RichText] =
    if (i < 0 || i >= shape.size || shape(i).nonEmpty) None
    else children.get.lift(i) match {
      case Some(r: RichText) => Some(r)
      case _ => None
    }

  // line `i`'s runs, with the passages in it marked
  private def runsOf(i: Int): List[TextRun] = {
    val all = parts()
    val runs = if (i < all.size) all(i).runs else Nil
    marks match {
      case Some(v) => Passages.marked(runs, v().lift(i).getOrElse(Vector.empty))
      case None => runs
    }
  }

  // line `i`, wrapped to the paragraph's width
  private def line(i: Int): RichText = new RichText {
    size.width := ParagraphView.this.size.width()
    font.size @= points
    // (the words' own colour bound only where it is not the one a RichText binds already: a quote's, or the app's,
    // `MarkdownStyle.textColor`)
    if (ctx.quiet || ctx.style.textColor.nonEmpty) color := ctx.style.wordsColor(ctx.quiet)
    direction @= ctx.direction
    wrapAnywhere @= true
    follow = href => ctx.press(href, this)
    runs @= runsOf(i)
  }

  override def kind: String = "ParagraphView"
}

object ParagraphView {
  /** Whether a line of `runs`, drawn `direction`, runs the way the page does (`everyui.i18n.Direction.rtl`): its own
    * way where it is given one, the page's where it inherits it, else by its first letter with a direction
    * (`everyui.text.Bidi.firstStrong`); a line with none is not known to. */
  def runsThePageWay(direction: everyui.component.types.TextDirection, runs: List[TextRun]): Boolean = {
    val rtl = direction match {
      case everyui.component.types.TextDirection.RightToLeft => Some(true)
      case everyui.component.types.TextDirection.LeftToRight => Some(false)
      case everyui.component.types.TextDirection.Inherit => Some(everyui.i18n.Direction.rtl())
      case _ => everyui.text.Bidi.firstStrong(runs.map(_.text).mkString)
    }
    rtl.contains(everyui.i18n.Direction.rtl())
  }

  /** The links of `content` drawn as `lines`, and, where a press on a mention is answered (`pressesMentions`), its
    * mentions, each once. */
  def linksOf(content: MdPieces, lines: Vector[MdPart], pressesMentions: Boolean): List[(String, String)] = {
    val own = MarkdownRuns.linksIn(content)
    if (!pressesMentions) own
    else own ++ lines.flatMap(_.runs)
      .filter(r => everyui.component.RichText.acts(r.href)).map(r => (r.text, r.href))
      .foldLeft(List.empty[(String, String)])((out, l) => if (out.exists(_._2 == l._2)) out else out :+ l)
  }

  /** The runs of each line of words of `lines`, the pictures left out. */
  def wordsOf(lines: Vector[MdPart]): Vector[List[TextRun]] =
    if (lines.exists(_.image.nonEmpty)) lines.filter(_.image.isEmpty).map(_.runs) else lines.map(_.runs)

  /** The widest of `widths`, 0 for none (in a loop: a fold went through an iterator at every token). */
  def widest(widths: Vector[Double]): Double = {
    var w = 0.0
    var i = 0
    while (i < widths.size) {
      w = math.max(w, widths(i))
      i += 1
    }
    w
  }

  /** Whether line `now` is line `was` with more words after it: every run as it was but the last, whose words it
    * starts with (the rest as it was), and any more after that. */
  def grew(was: List[TextRun], now: List[TextRun]): Boolean = {
    var a = was
    var b = now
    while (a.nonEmpty && a.tail.nonEmpty && b.nonEmpty && a.head == b.head) {
      a = a.tail
      b = b.tail
    }
    a.isEmpty || (a.tail.isEmpty && b.nonEmpty && (a.head == b.head ||
      (Inlines.at(b.head.text, a.head.text, 0) && TextRun.alike(a.head, b.head))))
  }
}
