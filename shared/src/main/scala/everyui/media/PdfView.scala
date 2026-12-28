package everyui.media

import everyui.Color
import everyui.component.{Button, Column, Container, IconButton, Row, ScrollBar, TextView}
import everyui.event.{Key, KeyEvent, PointerDrag}
import everyui.file.Files
import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.render.{Gestures, PdfAccess, Platform}
import everyui.theme.Theme
import reactify.*

/** A PDF, drawn by the platform's own renderer and laid out by EveryUI: its pages one under another on a grey ground,
  * scrolled with the wheel, a finger or the keys (the arrows, Page Up and Down, Home and End), zoomed with Ctrl or
  * Command and the wheel, a pinch, or Ctrl + and -, fitted to the view's width (`PdfFit.Width`, the default) or a whole
  * page (`PdfFit.Page`), and a bar along its top (`toolbar`) with the page before and after, which page of how many, the
  * zoom and the two fits. Only the pages in sight are drawn, each at the screen's own pixels for its zoom, and drawn
  * again once a zoom settles. Where a scroll shows a bar (`ScrollBar.drawn`: the desktop, and the web but for a touch
  * screen alone) it draws a ScrollContainer's thin bar down its right side, and along its foot while a zoom makes the
  * pages wider than the view: dragged, it scrolls there; a press on its track either side pages by the view's height
  * (or width). A click or a press on the pages gives it the focus, for its keys, as a list's does.
  *
  * Words are selected by dragging across them (a finger drags the pages instead), and copied with Ctrl or Command C,
  * where the renderer reads them (`PdfDocument.readsWords`: not Android's before Android 15). `selection` is what is
  * selected.
  *
  * Where it cannot show the PDF (`problem`: damaged, locked, unreadable, or nothing here renders PDFs) it says why and
  * offers to open it in another app and to save it, where the platform can. `pageCount` and `page` (from 0; set it to
  * go there) say where the reader is.
  *
  * {{{
  *   val pdf = new PdfView
  *   pdf.source @= Some(PdfSource.Bytes(bytes))
  *   pdf.page.attach(p => status.content @= s"${p + 1} / ${pdf.pageCount()}")
  * }}} */
class PdfView extends Container {
  /** What it shows; None shows nothing. */
  val source: Var[Option[PdfSource]] = own(Var[Option[PdfSource]](None))
  /** The file's name, offered as a save's (`save`). */
  val name: Var[String] = own(Var("document.pdf"))
  /** Whether the bar of buttons along the top is shown. */
  val toolbar: Var[Boolean] = own(Var(true))
  /** How the pages are sized; setting `zoom` makes it `PdfFit.Zoom`. */
  val fit: Var[PdfFit] = own(Var[PdfFit](PdfFit.Width))
  /** How large the pages are drawn, 1 being a page's own size (a point a 72nd of an inch, a unit a 96th, as a browser's
    * 100%); it follows a fit while one is chosen. */
  val zoom: Var[Double] = own(Var(1.0))
  private val counted: Var[Int] = own(Var(0))
  /** How many pages the document has; 0 until it is open. */
  val pageCount: Val[Int] = own(Val(counted()))
  /** The page being read (from 0): the one at the top of the view. Set it to go to a page. */
  val page: Var[Int] = own(Var(0))
  private val troubled: Var[Option[PdfProblem]] = own(Var[Option[PdfProblem]](None))
  /** Why the PDF is not shown, once it is known; None while it shows (or opens). */
  val problem: Val[Option[PdfProblem]] = own(Val(troubled()))
  private val chosen: Var[String] = own(Var(""))
  /** The words selected, as a copy would put them. */
  val selection: Val[String] = own(Val(chosen()))
  /** Whether its scroll bars show, where a scroll shows one (`ScrollBar.drawn`), as a ScrollContainer's `bar`: off, it
    * draws none, and scrolls as before. */
  val scrollbars: Var[Boolean] = own(Var(true))

  // the document, its bytes (for a save, an open elsewhere), and its pages as laid out
  private var doc: Option[PdfDocument] = None
  private var bytes: Option[Array[Byte]] = None
  private var opening = 0
  private var sizes: Vector[(Double, Double)] = Vector.empty
  private var slots: Vector[PdfPageSlot] = Vector.empty
  private var units = 4.0 / 3.0
  private var scrollX = 0.0
  private var scrollY = 0.0
  private var following = false
  private var drawSoon = false
  // a selection: where it began and where it reaches, each (page, word), and the pages' words as read
  private var words: Map[Int, List[PdfWord]] = Map.empty
  private var anchor: Option[(Int, Int)] = None
  private var reach: Option[(Int, Int)] = None
  private var fingerDown = false
  private var lastDrag: Option[(Double, Double)] = None

  private val bar: Container = new Container
  private val viewport: Container = new Container
  private val column: Container = new Container
  private val told: Container = Column(spacing = 12.0)()

  private val counter: TextView = TextView("", 13.0, Theme.text())
  private val percent: TextView = TextView("", 13.0, Theme.muted())

  // its scroll bars, down the view and along its foot, over the pages, where a scroll shows one: dragged, each sets the
  // scroll at once, so the page said follows; a press on the track either side pages by the view's height (or width)
  private val downBar: Option[ScrollBar] = if (!ScrollBar.drawn) None else Some(new ScrollBar(viewport, vertical = true,
    to => scrollTo(scrollX, to), Some(way => scrollBy(0.0, way * viewport.size.height()))))
  private val acrossBar: Option[ScrollBar] = if (!ScrollBar.drawn) None else Some(new ScrollBar(viewport,
    vertical = false, to => scrollTo(to, scrollY), Some(way => scrollBy(way * viewport.size.width(), 0.0))))

  focusable @= true
  // a click on it focuses it, for its keys, as a list's does (`Component.clickFocus`); a press on the pages does too
  // (`pressed`), as the drag there takes the press from the click
  clickFocus @= true
  clipsToBox @= Some(true)
  viewport.clipsToBox @= Some(true)
  viewport.backgroundColor @= PdfView.ground
  viewport.children += column
  bar.backgroundColor := Theme.surface()
  told.visible @= false

  private val tools: Container = Row(spacing = 4.0, middle = true)(
    new IconButton(MaterialIcon("navigate_before", ""), Words("pdf.previous"), () => previous()),
    counter,
    new IconButton(MaterialIcon("navigate_next", ""), Words("pdf.next"), () => next()),
    new IconButton(MaterialIcon("zoom_out", ""), Words("pdf.zoomOut"), () => zoomOut()),
    percent,
    new IconButton(MaterialIcon("zoom_in", ""), Words("pdf.zoomIn"), () => zoomIn()),
    new IconButton(MaterialIcon("width_normal", ""), Words("pdf.fitWidth"), () => fit @= PdfFit.Width),
    new IconButton(MaterialIcon("fit_screen", ""), Words("pdf.fitPage"), () => fit @= PdfFit.Page))
  tools.position.left @= 8.0
  tools.position.top @= 4.0
  bar.children += tools
  children ++= List(viewport, bar, told)

  size.width.attach(_ => arrange())
  size.height.attach(_ => arrange())
  toolbar.attach(_ => arrange())
  fit.attach(_ => arrange())
  source.attach(s => load(s))
  page.attach(p => if (!following) goTo(p))
  counted.attach(_ => count())
  zoom.attach { _ =>
    if (!following) {
      if (fit() == PdfFit.Zoom) arrange() else fit @= PdfFit.Zoom
    }
    count()
  }
  page.attach(_ => count())

  // ---- what the person does ----
  // The wheel is heard on the pages' viewport (and on the bar of buttons, which is beside it, not over it), not on the
  // view itself: the viewport's gestures (`Gestures.take`) keep the wheel from the page on the web, which stops it
  // there, so a wheel heard on the view never came at all and its pages did not scroll in a browser.
  viewport.event.pointer.wheel.attach(e => wheeled(e))
  bar.event.pointer.wheel.attach(e => wheeled(e))
  Gestures.take(viewport.node, (f, _, _) => zoomBy(f), () => ())
  viewport.event.pointer.down.attach(e => pressed(e))
  new PointerDrag(viewport, (x, y) => dragged(x, y), () => lastDrag = None, (_, _) => doc.nonEmpty)
  event.key.down.attach(k => keyed(k))
  scrollbars.attach(_ => bars())

  /** The next page, and the one before. */
  def next(): Unit = goTo(page() + 1)
  def previous(): Unit = goTo(page() - 1)

  /** Larger and smaller by a step (a quarter), from 1/4 to 8 times a page's own size. */
  def zoomIn(): Unit = zoomBy(1.25)
  def zoomOut(): Unit = zoomBy(0.8)

  /** Every word of the document selected (those of pages already read). */
  def selectAll(): Unit = if (sizes.nonEmpty) readAll(() => {
    val last = sizes.length - 1
    anchor = Some((0, 0))
    reach = Some((last, math.max(0, words.getOrElse(last, Nil).length - 1)))
    selected()
  })

  /** The selection on the clipboard. */
  def copy(): Unit = if (chosen().nonEmpty) everyui.clipboard.Clipboard.copy(chosen())

  /** The PDF saved where the person chooses (the platform's save), as `name`. */
  def save(): Unit = bytes.foreach(b => Files.save(b, name(), Some("application/pdf")).startUnit())

  /** The PDF opened in the app the platform opens PDFs in (a browser's tab on the web). */
  def openElsewhere(): Unit = bytes.foreach(b => Platform.openUrl(Files.source(b, "application/pdf")))

  // its pages scrolled as fast as the app's scrolls go (`ScrollContainer.defaults`); a zoom by the turn as it came
  private def wheeled(e: everyui.event.PointerEvent): Unit = {
    val k = everyui.component.ScrollContainer.speed(e, everyui.component.ScrollContainer.defaults.wheelSpeed(),
      everyui.component.ScrollContainer.defaults.touchpadSpeed())
    if (e.primary || e.ctrl) zoomBy(math.pow(2.0, -math.max(-1000.0, math.min(1000.0, e.y)) / 250.0))
    else if (e.shift && e.x == 0.0) scrollBy(e.y * k, 0.0)
    else scrollBy(e.x * k, e.y * k)
  }

  // a press on the pages: a finger's drags them, the mouse's selects words, and either gives it the focus for its keys,
  // where a click would (the drag takes the press, and the viewport is not what has the focus)
  private def pressed(e: everyui.event.PointerEvent): Unit = {
    fingerDown = e.finger
    if (focusable() && everyui.focus.Focus.clickFocuses(this) && !focused()) focus()
  }

  // ---- the document ----
  private def load(s: Option[PdfSource]): Unit = {
    opening += 1
    val mine = opening
    shut()
    troubled @= None
    bytes = None
    s match {
      case None => arrange()
      case Some(_) if !PdfAccess.renders() =>
        s.foreach {
          case PdfSource.Bytes(b) => bytes = Some(b)
          case _ => ()
        }
        failed(PdfProblem.NoRenderer)
      case Some(PdfSource.Bytes(b)) => open(mine, b)
      case Some(other) => PdfAccess.read(other, {
        case Right(b) => if (mine == opening) open(mine, b)
        case Left(why) => if (mine == opening) failed(PdfProblem.Unreadable(why))
      })
    }
  }

  private def open(mine: Int, b: Array[Byte]): Unit = {
    bytes = Some(b)
    PdfAccess.open(b, {
      case Right(d) =>
        if (mine != opening) d.close()
        else {
          doc = Some(d)
          sizes = Vector.tabulate(d.pageCount)(i => d.pageSize(i))
          slots = Vector.tabulate(d.pageCount)(i => new PdfPageSlot(i))
          column.children @= slots
          scrollX = 0.0
          scrollY = 0.0
          following = true
          page @= 0
          following = false
          arrange()
          counted @= d.pageCount
        }
      case Left(why) => if (mine == opening) failed(why)
    })
  }

  private def shut(): Unit = {
    slots.foreach(_.letGo(doc))
    doc.foreach(_.close())
    doc = None
    sizes = Vector.empty
    slots = Vector.empty
    column.children @= Vector.empty
    words = Map.empty
    anchor = None
    reach = None
    chosen @= ""
    counted @= 0
    bars()
  }

  private def failed(why: PdfProblem): Unit = {
    Platform.log("[pdf] not shown: " + (why match {
      case PdfProblem.Damaged(detail) => "damaged (" + detail + ")"
      case PdfProblem.Unreadable(detail) => "unreadable (" + detail + ")"
      case PdfProblem.Encrypted => "encrypted"
      case PdfProblem.NoRenderer => "no renderer"
    }))
    troubled @= Some(why)
    var offers: Vector[everyui.component.Component] = Vector.empty
    if (bytes.nonEmpty && PdfView.opensFiles)
      offers = offers :+ new Button(Words("pdf.open"), () => openElsewhere(), glyph = Some(MaterialIcon("open_in_new", "")))
    if (bytes.nonEmpty && Files.savable)
      offers = offers :+ new Button(Words("pdf.save"), () => save(), glyph = Some(MaterialIcon("save_alt", "")))
    val said = TextView(why.words, 15.0, PdfView.ink)
    said.size.width := told.size.width()
    told.children @= Vector(said, Row(spacing = 8.0)(offers*))
    arrange()
  }

  // ---- the layout ----
  private def barHeight: Double = if (toolbar() && troubled().isEmpty) PdfView.barHeight else 0.0

  private def arrange(): Unit = {
    val w = size.width()
    val h = size.height()
    bar.visible @= barHeight > 0.0
    bar.size.width @= w
    bar.size.height @= barHeight
    viewport.position.top @= barHeight
    viewport.size.width @= w
    viewport.size.height @= math.max(0.0, h - barHeight)
    told.visible @= troubled().nonEmpty
    told.position.left @= 24.0
    told.position.top @= 24.0
    told.size.width @= math.max(0.0, w - 48.0)
    if (sizes.nonEmpty && w > 0.0) {
      units = fitted()
      following = true
      zoom @= units * 0.75
      following = false
      place()
    }
    count()
  }

  // units to a point for the fit chosen
  private def fitted(): Double = {
    val room = viewport.size.width() - 2.0 * PdfView.margin
    val tall = viewport.size.height() - 2.0 * PdfView.margin
    val widest = sizes.map(_._1).max
    val tallest = sizes.map(_._2).max
    val byWidth = math.max(0.05, room / widest)
    fit() match {
      case PdfFit.Width => byWidth
      case PdfFit.Page => math.max(0.05, math.min(byWidth, tall / tallest))
      case PdfFit.Zoom => zoom() * 4.0 / 3.0
    }
  }

  private def tops: Vector[Double] = {
    var y = PdfView.margin
    sizes.map { s =>
      val top = y
      y += s._2 * units + PdfView.gap
      top
    }
  }

  private def pagesWide: Double = sizes.map(_._1).max * units + 2.0 * PdfView.margin
  private def pagesTall: Double = sizes.map(_._2 * units + PdfView.gap).sum - PdfView.gap + 2.0 * PdfView.margin

  // the pages put where the scroll has them, the page at the top said, and those in sight drawn
  private def place(): Unit = {
    val vw = viewport.size.width()
    val vh = viewport.size.height()
    scrollX = math.max(0.0, math.min(scrollX, pagesWide - vw))
    scrollY = math.max(0.0, math.min(scrollY, pagesTall - vh))
    val across = math.max(vw, pagesWide)
    val at = tops
    column.position.left @= -scrollX
    column.position.top @= -scrollY
    column.size.width @= across
    column.size.height @= pagesTall
    var i = 0
    while (i < slots.length) {
      val s = slots(i)
      s.position.left @= (across - sizes(i)._1 * units) / 2.0
      s.position.top @= at(i)
      s.size.width @= sizes(i)._1 * units
      s.size.height @= sizes(i)._2 * units
      i += 1
    }
    marks()
    bars()
    // the page at the top: the last whose top is above the view's top edge (and the gap over it)
    var top = 0
    i = 0
    while (i < at.length) {
      if (at(i) <= scrollY + PdfView.margin) top = i
      i += 1
    }
    if (top != page()) {
      following = true
      page @= top
      following = false
    }
    drawLater()
  }

  private def count(): Unit = {
    counter.content @= (if (counted() == 0) "" else Words("pdf.page").replace("{page}", (page() + 1).toString)
      .replace("{count}", counted().toString))
    percent.content @= math.round(zoom() * 100.0).toString + "%"
  }

  private def goTo(p: Int): Unit = if (sizes.nonEmpty) {
    val to = math.max(0, math.min(sizes.length - 1, p))
    scrollY = tops(to) - PdfView.margin / 2.0
    place()
    if (page() != to) {
      following = true
      page @= to
      following = false
    }
  }

  private def scrollBy(dx: Double, dy: Double): Unit = scrollTo(scrollX + dx, scrollY + dy)

  // scrolled to `x` across and `y` down, as far as the pages go (a scroll bar's drag sets it here)
  private def scrollTo(x: Double, y: Double): Unit = if (sizes.nonEmpty) {
    scrollX = x
    scrollY = y
    place()
  }

  // the scroll bars told where the scroll is (none with no pages): the one along the foot only while the pages are wider
  // than the view, which it otherwise has nothing to scroll, and each stopping short of the corner while both show
  private def bars(): Unit = {
    val (vw, vh) = (viewport.size.width(), viewport.size.height())
    val (wide, tall) = if (sizes.isEmpty) (0.0, 0.0) else (pagesWide, pagesTall)
    val on = scrollbars() && sizes.nonEmpty
    downBar.foreach { b =>
      b.inset = if (wide > vw + 0.5) 8.0 else 0.0
      b.place(scrollY, tall, vh, on)
    }
    acrossBar.foreach { b =>
      b.inset = if (tall > vh + 0.5) 8.0 else 0.0
      b.place(scrollX, wide, vw, on)
    }
  }

  /** The pages' view, under the bar of buttons, which holds the scroll bars. */
  private[everyui] def pagesView: Container = viewport
  /** Its scroll bars (`ScrollBar.drawn`): down it, and along its foot. */
  private[everyui] def downScrollBar: Option[ScrollBar] = downBar
  private[everyui] def acrossScrollBar: Option[ScrollBar] = acrossBar
  override private[everyui] def barDown: Boolean =
    scrollbars() && sizes.nonEmpty && pagesTall > viewport.size.height() + 0.5
  /** How far its pages are scrolled, across and down, in pixels; and the page it says it is on ("1 of 5"). */
  private[everyui] def scrolled: (Double, Double) = (scrollX, scrollY)
  private[everyui] def pageSaid: String = counter.content()

  // a zoom about the view's middle, the same point of the page kept there
  private def zoomBy(f: Double): Unit = if (sizes.nonEmpty) {
    val was = units
    val now = math.max(0.25, math.min(8.0, zoom() * f)) * 4.0 / 3.0
    val mx = scrollX + viewport.size.width() / 2.0
    val my = scrollY + viewport.size.height() / 2.0
    following = true
    zoom @= now * 0.75
    following = false
    fit @= PdfFit.Zoom
    units = now
    scrollX = mx * now / was - viewport.size.width() / 2.0
    scrollY = my * now / was - viewport.size.height() / 2.0
    place()
    count()
  }

  private def keyed(k: KeyEvent): Unit = if (doc.nonEmpty) {
    val vh = viewport.size.height()
    if (k.primary && (k.name == "c" || k.name == "C")) copy()
    else if (k.primary && (k.name == "a" || k.name == "A")) selectAll()
    else if (k.primary && (k.name == "=" || k.name == "+")) zoomIn()
    else if (k.primary && k.name == "-") zoomOut()
    else k.key match {
      case Key.ArrowDown => scrollBy(0.0, 48.0)
      case Key.ArrowUp => scrollBy(0.0, -48.0)
      case Key.ArrowLeft => scrollBy(-48.0, 0.0)
      case Key.ArrowRight => scrollBy(48.0, 0.0)
      case Key.PageDown | Key.Space => scrollBy(0.0, vh * 0.9)
      case Key.PageUp => scrollBy(0.0, -vh * 0.9)
      case Key.Home => goTo(0)
      case Key.End => goTo(sizes.length - 1)
      case _ => ()
    }
  }

  // ---- drawing the pages in sight ----
  private def drawLater(): Unit = if (!drawSoon) {
    drawSoon = true
    Platform.after(PdfView.settle, () => {
      drawSoon = false
      draw()
    })
  }

  private def draw(): Unit = doc.foreach { d =>
    val vh = viewport.size.height()
    val at = tops
    val pixels = units * math.max(1.0, Platform.pixelRatio())
    var i = 0
    while (i < slots.length) {
      val top = at(i) - scrollY
      val bottom = top + sizes(i)._2 * units
      val near = bottom >= -vh && top <= 2.0 * vh
      if (near) slots(i).draw(d, pixels) else slots(i).letGo(Some(d))
      i += 1
    }
  }

  // ---- selecting words ----
  private def dragged(x: Double, y: Double): Unit = if (fingerDown) {
    lastDrag.foreach(l => scrollBy(l._1 - x, l._2 - y))
    lastDrag = Some((x, y))
  } else doc.filter(_.readsWords).foreach { d =>
    val first = lastDrag.isEmpty
    lastDrag = Some((x, y))
    hit(x, y).foreach { case (p, px, py) =>
      within(d, p) { list =>
        val index = nearest(list, px, py)
        if (index >= 0) {
          if (first) anchor = Some((p, index))
          reach = Some((p, index))
          selected()
        }
      }
    }
  }

  // the page under the viewport's point, and the point on it in points
  private def hit(x: Double, y: Double): Option[(Int, Double, Double)] = {
    val at = tops
    var found: Option[(Int, Double, Double)] = None
    var i = 0
    while (i < slots.length) {
      val left = slots(i).position.left() - scrollX
      val top = at(i) - scrollY
      if (y >= top - PdfView.gap && y <= top + sizes(i)._2 * units + PdfView.gap)
        found = Some((i, (x - left) / units, (y - top) / units))
      i += 1
    }
    found
  }

  private def within(d: PdfDocument, p: Int)(f: List[PdfWord] => Unit): Unit = words.get(p) match {
    case Some(list) => f(list)
    case None => d.words(p, list => {
      words = words + (p -> list)
      f(list)
    })
  }

  private def readAll(andThen: () => Unit): Unit = doc.foreach { d =>
    def from(p: Int): Unit = if (p >= sizes.length) andThen() else within(d, p)(_ => from(p + 1))
    from(0)
  }

  // the word at a point, else the nearest before it in reading order
  private def nearest(list: List[PdfWord], x: Double, y: Double): Int = {
    var best = -1
    var bestDistance = Double.MaxValue
    var i = 0
    list.foreach { w =>
      val dx = if (x < w.left) w.left - x else if (x > w.left + w.width) x - w.left - w.width else 0.0
      val dy = if (y < w.top) w.top - y else if (y > w.top + w.height) y - w.top - w.height else 0.0
      val distance = dy * 4.0 + dx
      if (distance < bestDistance) {
        bestDistance = distance
        best = i
      }
      i += 1
    }
    best
  }

  private def selected(): Unit = {
    val (from, to) = (anchor, reach) match {
      case (Some(a), Some(r)) => if (a._1 < r._1 || a._1 == r._1 && a._2 <= r._2) (a, r) else (r, a)
      case _ => ((0, 0), (-1, -1))
    }
    var text = ""
    var p = 0
    while (p < slots.length) {
      val list = words.getOrElse(p, Nil)
      val inside = if (p < from._1 || p > to._1) Nil else list.zipWithIndex.filter { case (_, i) =>
        (p > from._1 || i >= from._2) && (p < to._1 || i <= to._2)
      }.map(_._1)
      slots(p).mark(inside, units)
      var last: Option[PdfWord] = None
      inside.foreach { w =>
        last.foreach(l => text = text + (if (w.top > l.top + l.height * 0.5) "\n" else " "))
        text = text + w.text
        last = Some(w)
      }
      if (inside.nonEmpty && p < to._1) text = text + "\n"
      p += 1
    }
    chosen @= text
  }

  private def marks(): Unit = if (anchor.nonEmpty) selected()

  override def kind: String = "PdfView"
}

object PdfView {
  /** The ground the pages lie on, and the words said where a PDF does not show. */
  val ground: Color = Color.fromHex("#525659")
  val ink: Color = Color.fromHex("#f1f1f1")
  /** The bar's height, the room about the pages and between them. */
  val barHeight: Double = 44.0
  val margin: Double = 16.0
  val gap: Double = 12.0
  /** How long a zoom or a scroll rests before the pages in sight are drawn again. */
  val settle: Double = 0.12
  /** A selection's colour over the words. */
  val selectionColour: Color = Color.fromHex("#3d7eff").withAlpha(0.35)

  /** Whether the platform opens a file in another app (`openElsewhere`). */
  def opensFiles: Boolean = PdfAccess.opensFiles()
}
