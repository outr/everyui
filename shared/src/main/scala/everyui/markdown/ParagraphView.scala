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
  * words for it (`inlines`, as an answer streams in) are drawn in place while its lines and pictures stay as they
  * were. Where it holds links it takes the focus, and Enter (a remote's OK) follows its link, or offers its links in a
  * menu where it has several; a click or a tap on a link follows it where the platform draws links. What its links say
  * (a title, or the app's words: `Link.describe`) shows as the pointer rests on one and, in a `Tooltip`, as the keys
  * bring the focus to it where the focus shows tips, and beside each in its menu. Its words run the
  * way the view says (`MarkdownContext.direction`), and a word too long for a line (a URL, a path) is broken where it
  * must be. Passages are marked in its lines (`Markable`) unless it is not `markable` (raw HTML, shown as code). */
class ParagraphView(content: List[MdInline], ctx: MarkdownContext, width: => Double, points: Double,
                    weight: Int = 400, markable: Boolean = true) extends Container with Markable {
  /** What it shows. */
  val inlines: Var[List[MdInline]] = own(Var(content))
  // its lines as runs, worked out once for each change of its words, the theme or the mentions, for everything that
  // reads them (its lines, their measures, its links)
  private val parts: Val[List[MdPart]] = own(Val(MarkdownRuns.parts(inlines(), points, weight, ctx.breaks,
    ctx.mentions(), ctx.pressesMentions())))
  // its links, and the mentions a press on answers (`MarkdownContext.pressesMentions`), each once
  private val links: Val[List[(String, String)]] = own(Val(MarkdownRuns.links(inlines()) ++
    (if (!ctx.pressesMentions()) Nil
      else parts().flatMap(_.runs)
        .filter(r => everyui.component.RichText.acts(r.href)).map(r => (r.text, r.href))
        .foldLeft(List.empty[(String, String)])((out, l) => if (out.exists(_._2 == l._2)) out else out :+ l))))
  // its lines' shape as last made: the picture each holds, none for words
  private var shape: List[Option[String]] = Nil
  // where the view measures (`MarkdownContext.measures`): each line again on one line, out of sight, its width kept and
  // what measured it let go
  private lazy val probes: TextProbes = new TextProbes(this)
  private val pictures: Var[Boolean] = own(Var(false))

  /** How wide it would be drawn on its own: its widest line, or none where it holds a picture (which takes the
    * width) or the view does not measure, nor until each line's width has been read (`TextProbes`), where a line not
    * yet read is 0 wide for want of the read: a message's bubble sized by it was laid out at no width, its words read
    * there, and all of it again once they were. As its words change it is as wide as they were until they are read
    * again, or none where they are other lines. */
  val natural: Val[Option[Double]] = own(Val(
    if (!ctx.measures || pictures()) None else probes.widths().map(_.foldLeft(0.0)((w, l) => math.max(w, l)))))
  // the runs of each line of words, measured where the view measures
  private val measured: Val[Vector[List[TextRun]]] = own(Val(if (!ctx.measures) Vector.empty
    else parts().toVector.filter(_.image.isEmpty).map(_.runs)))
  private var lineCount = -1
  // the lines last measured
  private var lastLines: Vector[List[TextRun]] = Vector.empty
  // the passages marked in each line, once there have been some (`mark`): until then nothing is kept for them
  private var marks: Option[Var[Vector[Vector[MarkSpan]]]] = None

  size.width := width
  layout @= Some(VerticalLayout(0.0))
  focusable := links().nonEmpty
  radius @= 4.0
  backgroundColor := (if (focusShown()) FocusLook.fillOf(Theme.controlLit()) else Color.Clear)
  inlines.attach(_ => build())
  build()
  if (ctx.measures) {
    measured.attach(measure)
    measure(measured())
  }

  override def keepsKey(key: Key): Boolean = key == Key.Enter && links().nonEmpty
  event.key.down.attach(k => if (k.key == Key.Enter) openLinks())

  // what its links say (`tip`) shown as the keys bring the focus to it, where the focus shows tips: a
  // pointer resting on a link has the run's own
  private lazy val pointerOver: Val[Boolean] = event.pointer.over
  // followed from the first link, before the focus asks, and not by a paragraph with none
  if (links().nonEmpty) pointerOver
  links.attach(l => if (l.nonEmpty) pointerOver)
  focusShown.attach { on =>
    if (on && Tooltip.onFocus() && !pointerOver()) Tooltip.askFor(this, () => tip)
    else if (!on) Tooltip.hideFor(this)
  }
  onDispose(() => Tooltip.hideFor(this))

  /** What its links say as the pointer rests on them (a Markdown link's title, or the app's words for it:
    * `Link.describe`), by `href`, for those that say something. */
  def titles: Map[String, String] = parts().flatMap(_.runs).filter(_.href.nonEmpty).map(Link.titled)
    .foldLeft(Map.empty[String, String])((out, r) =>
      if (r.title.isEmpty || out.contains(r.href)) out else out.updated(r.href, r.title))

  /** What the focus on it shows in a tip: its link's words where it has one, each link's words after its own where it
    * has several (those with none left out), and nothing where none say anything. */
  def tip: Option[String] = {
    val said = titles
    val all = links().filter(l => said.contains(l._2))
    if (all.isEmpty) None
    else if (links().size == 1) Some(said(all.head._2))
    else Some(all.map(l => (if (l._1.trim.isEmpty) "" else l._1.trim + ": ") + said(l._2)).mkString("; "))
  }

  /** Its link followed, or its links offered to choose from, each with what it says (`titles`) or its address. */
  def openLinks(): Unit = {
    val all = links()
    if (all.size == 1) ctx.press(all.head._2, this)
    else if (all.size > 1) {
      val said = titles
      Menu.below(this, all.map(l => MenuItem(if (l._1.trim.isEmpty) l._2 else l._1, () => ctx.press(l._2, this),
        detail = said.getOrElse(l._2, if (Link.appOwn(l._2)) "" else l._2))))
    }
  }

  /** Its lines made again where they are no longer the same lines and pictures; otherwise their words follow
    * `inlines` where they stand. */
  private def build(): Unit = {
    val made = parts()
    // (compared line by line, nothing made for the lines as they stream in)
    var was = shape
    var next = made
    while (was.nonEmpty && next.nonEmpty && was.head == next.head.image.map(_.src)) {
      was = was.tail
      next = next.tail
    }
    if (was.nonEmpty || next.nonEmpty) {
      shape = made.map(_.image.map(_.src))
      pictures @= made.exists(_.image.nonEmpty)
      val old = children().filterNot(c => ctx.measures && probes.held.exists(_ eq c))
      val lines = made.indices.toVector.map(i => made(i).image match {
        case Some(image) => new MarkdownImage(image, ctx, size.width())
        case None => line(i)
      })
      children @= (if (ctx.measures) lines ++ probes.held else lines)
      old.foreach(_.dispose())
    }
  }

  // each line's words measured on one line, as they would be drawn on their own: afresh where they are other lines; as
  // they stream in, in the probes measuring them already, only a line that changed measured again (`TextProbes.follow`)
  private def measure(lines: Vector[List[TextRun]]): Unit = {
    val fresh = lines.size != lineCount
    lineCount = lines.size
    val was = lastLines
    lastLines = lines
    // (nothing to read where each line is as it was, or read as at least as wide as matters and only grew)
    val cap = ctx.measuredTo()
    val read = probes.widths()
    val settled = !fresh && was.size == lines.size && read.exists(_.size == lines.size) &&
      lines.indices.forall(i => lines(i) == was(i) || (read.get(i) >= cap && ParagraphView.grew(was(i), lines(i))))
    if (!settled) probes.follow(lines, shown => new RichText {
      whiteSpace @= WhiteSpace.NoWrap
      font.size @= points
      direction @= ctx.direction
      wrapAnywhere @= true
      runs @= shown
    }, fresh)
  }

  def markWords: Vector[String] = if (!markable) Vector.empty
    else parts().toVector.map(Passages.words)

  def mark(spans: Vector[Vector[MarkSpan]]): Unit = marks match {
    case Some(v) => if (v() != spans) v @= spans
    case None => if (spans.exists(_.nonEmpty)) {
      marks = Some(own(Var(spans)))
      // its lines bound again, to follow them
      children().zipWithIndex.foreach {
        case (r: RichText, i) => r.runs := runsOf(i)
        case _ => ()
      }
    }
  }

  def markUnit(i: Int): Component = children().lift(i).getOrElse(this)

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
    color := (if (ctx.quiet) Theme.muted() else Theme.text())
    direction @= ctx.direction
    wrapAnywhere @= true
    follow = href => ctx.press(href, this)
    runs := runsOf(i)
  }

  override def kind: String = "ParagraphView"
}

object ParagraphView {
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
      (b.head.text.startsWith(a.head.text) && a.head.copy(text = b.head.text) == b.head)))
  }
}
