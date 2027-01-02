package everyui.markdown

import everyui.Color
import everyui.component.{Component, Container, Link, Sight}
import everyui.component.types.TextDirection
import everyui.layout.VerticalLayout
import everyui.render.Platform
import everyui.seam.{ActionProvider, Actions}
import everyui.theme.{Palette, Theme}
import reactify.*

/** Markdown drawn with EveryUI's own components, so it looks the same on every platform: headings on the style's
  * scale, paragraphs with emphasis, code and links, code blocks coloured for their language and scrolled sideways,
  * quotes, lists and task lists, tables that scroll sideways, rules, and pictures. Raw HTML shows as the text it is.
  *
  * It lays itself out to the width it is given (`size.width`) and is as tall as its blocks, so it can sit in a chat's
  * bubble or a measured list row (`VirtualList(measuredRows = true)`). `content` can change at any time, and grow in place
  * while an answer streams in: only the last block is parsed again (`MarkdownStream`), the blocks before it keep
  * their components, and a paragraph or a code block that grows is drawn again in place.
  *
  * A link's click (or Enter on a paragraph that holds links, a remote's OK) goes to `onLink`, which by default shows a
  * path of this app in place and opens anything else (`Link.follow`). A picture's relative URL is found against
  * `base` (by default the platform's origin, `Platform.origin()`: the page's on the web). The words are in the style's
  * colours where it gives them (`MarkdownStyle.textColor`, `MarkdownStyle.codeSpanColor`); the rest are the theme's:
  * the link colour, the code wash and the quote bar are `Theme.extra` "markdown.link", "markdown.code" and
  * "markdown.quote" where the palette names them, else the accent, the raised colour and the border.
  *
  * {{{
  *   val answer = new MarkdownView(style = MarkdownStyle.compact, onLink = url => openInBrowser(url))
  *   answer.size.width := bubble.size.width() - 24.0
  *   answer.content := message().text        // grows token by token
  * }}}
  *
  * `direction` is which way its words run (`TextDirection.Auto` for words the app did not write: each paragraph, list
  * and quote then reads the way its own letters do); code always reads left to right. With `measures`, each paragraph
  * also measures its lines on one line, out of sight, so that `natural` says how wide it would be drawn on its own, as
  * a chat's bubble needs to be as narrow as a short reply. With `breaks`, a line break in the text is a line break
  * where Markdown would join the lines, as a chat's messages have it.
  *
  * A very long message in a chat's transcript (over `MarkdownView.atOnce` blocks) is made over several frames
  * (`MarkdownView.slice`): what shows of it at once, the rest a few blocks a frame, its height guessed until then and
  * what shows kept where it is. `built` says when it is whole, and `finishBuilding` makes it so now.
  *
  * On a Roku, which draws no styled runs, words keep the paragraph's own style. */
class MarkdownView(initial: String = "", val style: MarkdownStyle = MarkdownStyle(),
                   onLink: String => Unit = MarkdownView.follow, base: => String = Platform.origin(),
                   direction: TextDirection = TextDirection.Inherit, measures: Boolean = false,
                   breaks: Boolean = false) extends Container {
  /** The Markdown it shows. */
  val content: Var[String] = own(Var(initial))
  /** Whether its tables sort, filter, copy and export (`everyui.table.DataTable`), where the platform has them (not a
    * Roku or an Apple TV); off, each is drawn as it is. It starts as `MarkdownView.richTables` says, for every view an
    * app makes; changed, the view is drawn again. */
  val richTables: Var[Boolean] = own(Var(MarkdownView.richTables.get))
  /** How its tables are drawn (`TableLook`): by default a header band, every second row striped and rounded corners,
    * in the theme's colours. It starts as `MarkdownView.tableLook` says, for every view an app makes; changed, the
    * view is drawn again. */
  val tableLook: Var[TableLook] = own(Var(MarkdownView.tableLook.get))
  /** The names "@" and a name is drawn as a mention of (`Mentions`: in the mention colour on a faint wash, not in code
    * or a link): a chat's people, say. Changed, its paragraphs follow in place. */
  val mentions: Var[Set[String]] = own(Var(Set.empty[String]))
  /** What a press on a mention does (a click, a tap, or Enter on its paragraph), with the name as `mentions` has it and
    * the words it was pressed in, to show something by: none, and a mention is only drawn, not pressed. */
  val onMention: Var[Option[(String, Component) => Unit]] = own(Var(None))
  /** Where it `measures`, how wide a line need be read to, read as its lines change: a line read as at least this wide
    * that only grows (an answer streaming in) is not measured again, its width no longer mattering to whatever reads
    * `natural` (a chat's bubble, no wider than its widest). Unbounded unless the app says: every line is measured as
    * it changes. */
  var measuredTo: () => Double = MarkdownView.unbounded
  private var stream = new MarkdownStream
  // (a link that is the app's to answer, which only a mention is here, never followed as an address)
  private var context = MarkdownContext(style, href => if (!everyui.component.RichText.acts(href)) onLink(href),
    () => base, direction = direction, measures = measures, measuredTo = () => measuredTo(),
    breaks = breaks, richTables = () => richTables.get,
    tableLook = () => tableLook.get, mentions = () => mentions(), pressesMentions = () => onMention().nonEmpty,
    onMention = (name, at) => onMention.get.foreach(_(name, at)),
    blockActions = MarkdownView.everyView, shelf = if (measures) new everyui.component.ProbeShelf else null)
  // (what its paragraphs left to measure in let go with it)
  if (measures) onDispose(() => context.shelf.dispose())
  // what gives its blocks their actions, once the app asks for this view's own (`actions`, `blockActions`)
  private var actionsMade: Option[Actions[MarkdownBlock]] = None
  private var aliasMade: Option[BlockActionsAlias] = None
  private var drawn: Vector[MdBlock] = Vector.empty
  // its passages, and which are found, once the app gives some (`passages`)
  private var passagesMade: Option[Var[Vector[Passage]]] = None
  private var foundMade: Option[Var[Vector[Boolean]]] = None
  // what shows of the transcript's row its words are made for, where they are a message's: none anywhere else, where a
  // view is always made whole at once; and what makes the blocks not made yet, while there are some
  private val sight: Sight = Sight.now
  private var building: MarkdownBuild = null

  layout @= Some(VerticalLayout(style.spacing))
  /** Its style as it is drawn (`MarkdownStyle`): `style` to begin with; changed, it is drawn again in the new one. Made
    * the first time it is asked for. */
  lazy val styled: Var[MarkdownStyle] = {
    val v = own(Var(style))
    v.attach { s =>
      context = context.copy(style = s)
      layout @= Some(VerticalLayout(s.spacing))
      redraw()
    }
    v
  }
  content.attach(show)
  show(initial)
  // every block drawn again, its tables the other way or drawn anew
  richTables.attach(_ => redraw())
  tableLook.attach(_ => redraw())

  private def redraw(): Unit = {
    if (building != null) building.stop()
    val gone = children()
    stream = new MarkdownStream
    drawn = Vector.empty
    children @= Vector.empty
    gone.foreach(_.dispose())
    show(content())
  }

  /** How wide it would be drawn on its own, where it `measures`: its widest line (a list's and a quote's past their
    * indent), or none where a block takes all the width it is given (code, a table, a rule, a picture), as every block
    * does where it does not measure. */
  val natural: Val[Option[Double]] =
    if (!measures) own(Var[Option[Double]](None))
    else {
      val self = Vector(this)
      val widths = new NaturalWidth(this, () => self, 0.0)
      widths.follow()
      widths.width
    }

  /** The link whose letters are under `x`, `y` in its own box (from its top left), where there is one, in any of its
    * blocks (a paragraph, a heading, a list, a quote, a table's cell): its address, all its words (one wrapped over
    * lines is one link) and what it says on a hover (`RichText.linkAt`). None between links and beside the words. */
  def linkAt(x: Double, y: Double): Option[everyui.text.TextLink] = {
    if (building != null && building.missingAt(y)) building.finish()
    Link.under(this, absoluteLeft + x, absoluteTop + y)
  }

  /** The blocks it shows, as parsed. */
  def blocks: Vector[MdBlock] = stream.blocks

  /** Its words scrambled in over `duration` seconds (`everyui.motion.Reveal.scramble`): each letter a random one of its
    * script, settling into the real words from the first block's first letter to the last's, every block in its place
    * from the start. Links, headings, lists and tables keep their look; code (blocks and spans) and a list's marks stay
    * as they are throughout. The app's to play once, as the words arrive; nothing plays it again. */
  def scrambleIn(duration: Double = everyui.motion.Reveal.duration): Unit =
    everyui.motion.Reveal.scramble(this, duration)

  /** `text` shown: the blocks that did not change keep their components, a paragraph or code block that grew takes
    * its new content in place, and the rest are made. */
  private def show(text: String): Unit = {
    if (context.shelf != null) context.shelf.shown()
    val from = stream.update(text)
    val now = stream.blocks
    val was = drawn
    drawn = now
    if (building != null) {
      // (none of what was made left: as if shown for the first time)
      if (!building.follow(now, from)) {
        building.stop()
        begin(now)
      }
    }
    // (long where there was nothing, or next to it: words still to come, a dot for them)
    else if (sight != null && from == 0 && was.size <= 3 && now.size > MarkdownView.atOnce && gradual) begin(now)
    else MarkdownBlocks.follow(this, was, now, from, b => MarkdownBlocks.make(b, context, size.width()))
    if (passagesMade.nonEmpty) remark()
  }

  // whether it may be made over frames: not where passages are to be found in all of it
  private def gradual: Boolean = MarkdownView.slice.get.nonEmpty && !passagesMade.exists(_.get.nonEmpty)

  // `now` in place of all there was, what shows of it made and the rest over the frames to come
  private def begin(now: Vector[MdBlock]): Unit = {
    val gone = children()
    if (now.size > MarkdownView.atOnce && gradual) {
      building = new MarkdownBuild(this, sight, now, () => context.style, breaks,
        b => MarkdownBlocks.make(b, context, size.width()))
      building.start()
    }
    else {
      children @= Vector.empty
      MarkdownBlocks.follow(this, Vector.empty, now, 0, b => MarkdownBlocks.make(b, context, size.width()))
    }
    gone.foreach(c => if (!c.takenApart) c.dispose())
  }

  /** Whether all its blocks are made: always, but for a very long message's in a transcript, for the frames it takes
    * (`MarkdownView.slice`). */
  def built: Boolean = building == null

  /** All its blocks made now, where some wait for frames to come (`built`): for what reads the components it holds. What
    * needs them in EveryUI does so itself: `passages`, `linkAt` where nothing is made yet, the focus looking for where to
    * go, every word selected, a reveal (`scrambleIn`). `blocks`, `content` and what is copied or said of a message are
    * whole from the start. */
  def finishBuilding(): Unit = if (building != null) building.finish()

  // nothing more to make (`MarkdownBuild`)
  private[markdown] def wasBuilt(): Unit = building = null

  /** What can be done to each of its blocks from the buttons in its corner (`BlockAction`): providers, in order, each
    * handed a block (`MarkdownBlock`: what it is, what it is in, its Markdown and its words) and giving it none or more
    * actions. It follows `Markdown.blockActions` (by default a code block's Copy, "copy.code", and a quote's Copy
    * quote, "copy.quote") until it is changed; changed, its blocks are drawn again with its own. Made the first time it
    * is asked for, so a view never given any keeps nothing for them.
    * {{{
    *   view.actions.remove("copy.quote")                                       // no Copy quote here
    * }}} */
  def actions: Actions[MarkdownBlock] = actionsMade.getOrElse {
    val a = Markdown.blockActions.derive(this)
    actionsMade = Some(a)
    context = context.copy(blockActions = () => a.providers.get)
    // (drawn again only as its own list changes, not as one the app sets for every view does)
    a.providers.attach(_ => if (!a.providers.references.contains(Markdown.blockActions.providers)) redraw())
    a
  }

  /** Its `actions` as functions, as they were first given (`MarkdownBlock => List[BlockAction]`): set, its blocks are
    * drawn again with them.
    * {{{
    *   view.blockActions @= view.blockActions.get.filterNot(_ == BlockAction.copyQuote)    // no Copy quote here
    * }}} */
  def blockActions: Var[List[MarkdownBlock => List[BlockAction]]] = aliasMade.getOrElse {
    val alias = new BlockActionsAlias(actions)
    aliasMade = Some(alias)
    own(alias.functions)
    alias
  }.functions

  // ---- passages: nothing kept for them until the app gives some ----

  /** The passages highlighted in it (`Passage`): each where its words first are, outside code, on a wash of its tone
    * with a line of it under. Empty by default, and made the first time it is asked for, so a view never given any
    * keeps nothing for them. Changed, the marks follow in place; as the content changes (an answer streaming in) they
    * are found again, so one given before its words arrive is marked once they have. */
  def passages: Var[Vector[Passage]] = passagesMade.getOrElse {
    val v = own(Var(Vector.empty[Passage]))
    foundMade = Some(own(Var(Vector.empty[Boolean])))
    passagesMade = Some(v)
    v.attach(_ => remark())
    v
  }

  /** Which of `passages` are found in its words, one for each: kept up to date as either changes. */
  def passagesFound: Val[Vector[Boolean]] = {
    passages
    foundMade.get
  }

  /** What draws the start of passage `i` (a line, a table cell), to be brought into view: none where it is not found.
    * Which passage is under a point is `passageAt(x, y)`, and where one is drawn `passageBoxes`. */
  def passageAt(i: Int): Option[Component] = {
    val all = markables(this)
    passagesMade.flatMap { v =>
      val words = all.map(_.markWords)
      val spans = Passages.find(words.flatten, v())
      var k = 0
      var at: Option[Component] = None
      all.indices.foreach { b =>
        val n = words(b).size
        if (at.isEmpty) (0 until n).find(u => spans(k + u).exists(_.passage == i)).foreach(u => at = Some(all(b).markUnit(u)))
        k += n
      }
      at
    }
  }

  /** Which of `passages` is under `x`, `y` in its own box (from its top left), by its place in `passages`: the one
    * whose letters are there, on any line of one that wraps, in any block it runs through. Never by its words, which two
    * passages can share. Where two overlap it is the one whose wash is drawn there: on each line (each table cell), the
    * one that starts first, or the one given first where both start together. None beside the words, between two lines and
    * where the platform does not say (a Roku, an Apple TV). It only answers: a press is still the link's where the
    * words are one (`linkAt`), and a drag still selects. */
  def passageAt(x: Double, y: Double): Option[Int] =
    if (marked.isEmpty || !PassageBoxes.drawn(this)) None
    else {
      var found: Option[Int] = None
      marked.foreach { case (block, spans) =>
        var u = 0
        while (found.isEmpty && u < spans.size) {
          if (spans(u).nonEmpty) block.markText(u).foreach { t =>
            if (PassageBoxes.near(this, t, x, y))
              found = spans(u).find(s => PassageBoxes.under(this, t, s.from, s.to, x, y)).map(_.passage)
          }
          u += 1
        }
      }
      found
    }

  /** Where the passage at `index` of `passages` is drawn, in this view's own coordinates (pixels from its top left): a
    * box for each line it takes, in the order they read, through every paragraph, list item and table cell it runs
    * through. The last one's `end` is where the passage ends, to hang something of the app's at. Whole, where another
    * passage is drawn over part of it; cut to what shows, in a table scrolled sideways. Empty for a passage not found
    * or not given, while the view is hidden or not laid out, and on a Roku and an Apple TV. Read as it is asked, so ask
    * again once the view's width, content or passages have changed; nothing is kept or followed between. */
  def passageBoxes(index: Int): Vector[PassageBox] = marked.flatMap { case (block, spans) =>
    spans.indices.toVector.flatMap(u => spans(u).filter(_.passage == index).flatMap(s =>
      block.markText(u).toVector.flatMap(t => PassageBoxes.of(this, t, s.from, s.to))))
  }

  // each block with words and where the passages lie in them, as last marked: none until the app gives some
  private var marked: Vector[(Markable, Vector[Vector[MarkSpan]])] = Vector.empty

  // every block's passages found and marked again
  private def remark(): Unit = passagesMade.foreach { v =>
    if (v.get.nonEmpty) finishBuilding()
    val all = markables(this)
    val words = all.map(_.markWords)
    val spans = Passages.find(words.flatten, v())
    var k = 0
    var now: Vector[(Markable, Vector[Vector[MarkSpan]])] = Vector.empty
    all.indices.foreach { b =>
      val n = words(b).size
      val lie = spans.slice(k, k + n)
      all(b).mark(lie)
      if (lie.exists(_.nonEmpty)) now = now :+ (all(b), lie)
      k += n
    }
    marked = now
    val found = v().indices.toVector.map(p => spans.exists(_.exists(_.passage == p)))
    foundMade.foreach(f => if (f() != found) f @= found)
  }

  // the blocks under `c` that passages are marked in, in the order they read: not inside one, nor inside code
  private def markables(c: Component): Vector[Markable] = c match {
    case m: Markable => Vector(m)
    case _: CodeBlockView => Vector.empty
    case k: Container => k.children().flatMap(markables)
    case _ => Vector.empty
  }

  override def kind: String = "MarkdownView"
}

object MarkdownView {
  /** How long a frame is spent, in milliseconds, making the rest of a very long message (one of more than `atOnce`
    * blocks) in a transcript, once what shows of it is made: 4 by default, which leaves a frame its time for the
    * layout that follows and for everything else, all such messages sharing it. At least one block is made a frame,
    * however long it takes. None makes every message whole at once, as it was; so does a Roku, which is told of no
    * frames. A view that is not a transcript's message is always whole at once. */
  val slice: Var[Option[Double]] = Var(if (Platform.framesOnDemand()) Some(4.0) else None)
  /** The most blocks (paragraphs, headings, lists, tables, code blocks) a message has that is always made whole at once,
    * as nearly all are: no frame more and no height guessed. */
  val atOnce: Int = 40
  // no bound on how wide a line is measured to (`measuredTo`)
  private val unbounded: () => Double = () => Double.PositiveInfinity
  /** Whether a view made from now on starts with tables that sort, filter, copy and export (its `richTables`). */
  val richTables: Var[Boolean] = Var(true)
  /** How a view made from now on draws its tables (its `tableLook`). */
  val tableLook: Var[TableLook] = Var(TableLook())
  /** What gives the blocks of every view their actions (`BlockAction`), where a view is not given its own
    * (`blockActions`): `Markdown.blockActions` as functions, as they were first given, by default
    * `BlockAction.defaults`, a code block's Copy and a quote's Copy quote. An app adds its own, for any kind of block, or
    * takes one away; changed, the blocks drawn from then on follow it. */
  val blockActions: Var[List[MarkdownBlock => List[BlockAction]]] =
    new BlockActionsAlias(Markdown.blockActions).functions
  // what a view not given its own reads them through: one for every view, so a view keeps nothing for them
  private val everyView: () => List[ActionProvider[MarkdownBlock]] = () => Markdown.blockActions.providers.get

  /** Markdown `text` laid out `width` wide. */
  def apply(text: String, width: Double, style: MarkdownStyle = MarkdownStyle()): MarkdownView = {
    val view = new MarkdownView(text, style)
    view.size.width @= width
    view
  }

  /** What a link does unless the app says: a path of this app shown in place, anything else opened. */
  def follow(href: String): Unit = Link.follow(href, newTab = !everyui.component.RichText.inApp(href))

  def link(): Color = Theme.extra("markdown.link", Theme.accentText())
  /** How whole the code wash is drawn, the app's to say: `None` (the default), worked out as `codeOver` says, by the
    * theme's surfaces and the ground a block is on, its words kept at `codeContrast`; or `Some(a)`, the wash drawn `a`
    * whole (held to 0 to 1) behind every code block, terminal's block and code span, whatever it is on and whatever
    * the theme's surfaces are, even where its words then read at less than `codeContrast`, as the app chose:
    * `Some(1.0)` keeps it whole however see-through the surfaces are, `Some(0.5)` lets half a picture through. A
    * terminal's colours are still made to read on it (`codeReadOn`), as far as they can over a white picture and a
    * black one alike; the highlighted code's are the theme's, as they always are. Read as it is drawn, so a change
    * redraws every code wash shown. It is the app's `Theme.codeOpacity`, the same token under the name Markdown first
    * gave it: set either and both follow. */
  val codeOpacity: Var[Option[Double]] = Theme.codeOpacity
  /** The contrast every colour of the code's words keeps on the wash, over a white picture and a black one, where its
    * opacity is worked out (`codeOpacity` `None`) while the theme's surfaces let a picture through: 4.5 to 1, the
    * default (WCAG's AA for words), held to 1 to 21. An app that wants more of its picture through its code lowers it,
    * one that wants it easier to read raises it: at 3 to 1 a code span lets about 0.2 of a picture through in the
    * framework's dark palette and 0.26 in its light (0.09 and 0.1 at 4.5), and a block in a bubble at 0.8 is drawn 0.5
    * whole (0.57 to 0.59 at 4.5), a block still letting through no more than half what the bubble does; a terminal's
    * colours are drawn as at 4.5 whatever it is (`codeReadOn`). It changes nothing while the surfaces are whole, nor
    * where `codeOpacity` is given. Read as it is drawn, so a change redraws every code wash shown. */
  val codeContrast: Var[Double] = Var(4.5)

  // `codeOpacity`, held to 0 to 1, none where it is not a number (NaN, the one value not equal to itself)
  private def exact(): Option[Double] = codeOpacity().filter(a => a == a).map(a => math.max(0.0, math.min(1.0, a)))
  // `codeContrast`, held to 1 to 21, 4.5 where it is not a number
  private def floor(): Double = {
    val f = codeContrast()
    if (f != f) 4.5 else math.max(1.0, math.min(21.0, f))
  }

  /** The code wash behind a code span, and behind anything with nothing known under it: `codeOver` a ground that
    * lets all of what is behind it through. Whole while the theme's surfaces are (`Theme.surfaceOpacity` 1, the
    * default) and the app gives no `codeOpacity`, so an opaque theme's code is drawn exactly as it always was. */
  def codeBackground(): Color = codeOver(Color.Clear)

  /** The code wash on `ground`, the fill of the bubble or card it is in: `codeColour` drawn as whole as the app's
    * `codeOpacity` where it gives one; else `codeColour`, whole while the theme's surfaces are, or where the ground
    * lets nothing through; otherwise see-through enough that the block lets half as much of a picture behind through
    * as the ground around it does (one in a bubble at 0.8 about 0.1 of it), so it shows through the code a little
    * less than through the bubble, but never more than `codeLetThrough`, and only as much as leaves every colour of
    * the code's words reading at `codeContrast` (4.5 to 1) on the wash, the ground's own colour and a white picture or
    * a black one behind them, the worst there could be (one's own bubble, a wash of the accent, keeps a little more of
    * the code's ground). */
  def codeOver(ground: Color): Color = {
    val c = codeColour()
    val set = exact()
    val through = 1.0 - ground.alpha
    if (set.nonEmpty) { if (set.get >= 1.0) c else c.withAlpha(c.alpha * set.get) }
    else if (Theme.surfaceOpacity() >= 1.0 || through <= 0.0) c
    else {
      codeLetThrough()
      val a = washes.getOrElse(ground, {
        var a = 1.0 - math.min(through / 2.0, letThrough) / through
        while (a < 1.0 && !reads(c, a, ground, floorOf)) a = math.min(1.0, a + 0.01)
        washes = washes + (ground -> a)
        a
      })
      if (a >= 1.0) c else c.withAlpha(c.alpha * a)
    }
  }

  /** The code wash's own colour: `Theme.extra` "markdown.code" where the palette names it, else the raised colour. */
  def codeColour(): Color = Theme.extra("markdown.code", Theme.raised())

  /** The most of what is behind a code block that may show through it (0 to 0.5), worked out for the palette and
    * `codeContrast`: the most at which every colour a code block's words are drawn in (the text, muted for comments,
    * the words' tones of the accent and the states, the code and link colours an app names) keeps that contrast (4.5
    * to 1 unless the app says) on the wash over a white picture and over a black one: 0.09 for the framework's dark
    * palette and 0.1 for its light at 4.5, muted the first to fall short; none where a colour falls short on the wash
    * alone. */
  def codeLetThrough(): Double = {
    val p = Theme.palette()
    val f = floor()
    if (!(letThroughOf eq p)) {
      letThroughOf = p
      var named: List[Color] = Nil
      p.extras.foreach(e => if (e._1.startsWith("code.")) named = e._2 :: named)
      words = List(Theme.text(), Theme.muted(), Theme.accentText(), Theme.successText(), Theme.warningText(),
        Theme.dangerText(), Theme.infoText(), link()) ++ named
      legibleThrough = most(4.5)
      floorOf = -1.0
    }
    if (f != floorOf) {
      floorOf = f
      washes = Map.empty
      letThrough = if (f == 4.5) legibleThrough else most(f)
    }
    letThrough
  }
  private var letThroughOf: Palette = null
  private var floorOf: Double = 4.5
  private var letThrough: Double = 0.0
  // `codeLetThrough` at 4.5 to 1, the contrast `LogTheme.legible` takes a terminal's colours to
  private var legibleThrough: Double = 0.0
  private var words: List[Color] = Nil
  private var washes: Map[Color, Double] = Map.empty

  // the most of a picture that may show through the wash with every colour of the code's words at `f` to 1 over it
  private def most(f: Double): Double = {
    val c = codeColour()
    var t = 0.0
    while (t < 0.5 && reads(c, 1.0 - (t + 0.005), Color.Clear, f)) t += 0.005
    t
  }

  // whether every colour of the code's words reads at `f` to 1 on wash `c` drawn `a` whole over `ground`, over white
  // and black, the wash's alpha taken as it is drawn (to 1 part in 255)
  private def reads(c: Color, a: Double, ground: Color, f: Double): Boolean =
    List(Color.White, Color.Black).forall { behind =>
      val under = ground.withAlpha(1.0).blend(behind, 1.0 - ground.alpha)
      val shown = c.withAlpha(1.0).blend(under, 1.0 - Color.channel(a) / 255.0)
      words.forall(w => everyui.access.Access.contrast(w, shown) >= f)
    }

  /** The ground a terminal's colours are made to read on (`LogTheme.legible`, at 4.5 to 1) in a code block:
    * `codeColour` while the wash is whole (the theme's surfaces whole and no `codeOpacity`, or a `codeOpacity` of
    * 1), as it always was; otherwise the wash with the worst picture through it (white behind a dark wash, black
    * behind a light one), as much as shows through it (`codeLetThrough`, or all `codeOpacity` leaves), but no more
    * than `codeLetThrough` at 4.5 to 1 whatever `codeContrast` is: past that no colour reads at 4.5 over a white
    * picture and a black one alike, and taking them further towards the one would lose them over the other (at 3 to
    * 1 they would all be taken to white), so they are drawn as at 4.5. */
  def codeReadOn(): Color = {
    val c = codeColour()
    val set = exact()
    if (set.exists(_ >= 1.0) || (set.isEmpty && Theme.surfaceOpacity() >= 1.0)) c
    else {
      val dark = 0.2126 * c.red + 0.7152 * c.green + 0.0722 * c.blue <= 0.5
      val shows = codeLetThrough()
      val share = math.min(if (set.isEmpty) shows else 1.0 - set.get, legibleThrough)
      c.withAlpha(1.0).blend(if (dark) Color.White else Color.Black, share)
    }
  }
  /** A mention's colour, and the faint wash behind it (`mentions`): `Theme.extra` "markdown.mention" and
    * "markdown.mentionWash" where the palette names them, else the accent, and the accent faintly. */
  def mention(): Color = Theme.extra("markdown.mention", Theme.accentText())
  def mentionWash(): Color = Theme.extra("markdown.mentionWash", Theme.accent().withAlpha(0.14))
  def quoteBar(): Color = Theme.extra("markdown.quote", Theme.border())

  /** `url` found against `base`: a URL with a scheme (or a `data:` one) as it is; `//host/path` in the base's scheme;
    * `/path` on the base's origin; any other path under the base (its origin, where it is only one). No base leaves
    * it as it is. */
  def resolve(url: String, base: String): String =
    if (url.indexOf("://") >= 0 || url.startsWith("data:") || url.startsWith("mailto:") || base.isEmpty) url
    else {
      val root = if (base.endsWith("/")) base.substring(0, base.length - 1) else base
      val scheme = root.indexOf("://")
      val slash = if (scheme < 0) -1 else root.indexOf("/", scheme + 3)
      val origin = if (slash < 0) root else root.substring(0, slash)
      if (url.startsWith("//")) (if (scheme < 0) "https:" else root.substring(0, scheme + 1)) + url
      else if (url.startsWith("/")) origin + url
      else root + "/" + url
    }
}
