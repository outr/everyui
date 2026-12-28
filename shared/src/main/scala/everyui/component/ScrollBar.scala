package everyui.component

import everyui.event.PointerEvent
import everyui.i18n.Direction
import everyui.render.Platform
import everyui.theme.Theme

/** The thin bar a scroll draws along one edge where the platform draws none of its own (`ScrollBar.drawn`), for
  * anything that scrolls what it holds itself rather than in a ScrollContainer (a PdfView's pages), and the one a
  * ScrollContainer draws, along a rail's foot or down the side of one that scrolls down: a rounded handle 6 thick, in the theme's muted colour, over what
  * `host` holds, 2 in from its edge (along its foot, or down its right side, its left in a right-to-left language),
  * as long against the edge as what shows is against the whole (at least 24). It shows while there is more than shows
  * and it is not turned off (`shown`), as long as the pointer is over `host`, a moment after it scrolls (as a box of
  * lines' thin bar lingers), and while it is dragged. Dragging it scrolls `scrollTo` the offset it is dragged to; with
  * `paging`, a press on the track either side of it pages that way (-1 back, 1 on). Its parts are made as it is first
  * wanted, and put in `host`.
  *
  * The one driving it tells it where the scroll is as that changes (`place`): how far along, how long what it scrolls
  * is, and how long the view of it.
  *
  * {{{
  *   val bar = new ScrollBar(viewport, vertical = true, to => scrollTo(to), Some(by => scrollBy(by * height)))
  *   bar.place(offset, contentHeight, viewHeight)
  * }}} */
class ScrollBar(host: Container, val vertical: Boolean, scrollTo: Double => Unit,
                paging: Option[Int => Unit] = None) {
  /** Room left at its far end, which it stops short of: the corner another bar along the next edge runs into. */
  var inset: Double = 0.0
  /** Room left at its near end, as `inset` at its far one: the corner is there for a bar along the foot of what scrolls
    * in a right-to-left language, where the bar down its side is at the left. */
  private[component] var lead: Double = 0.0
  /** How much further in from its edge it stands than it otherwise would, clear of another bar along the same edge. */
  private[component] var aside: Double = 0.0
  /** Called as it is about to show, scrolls again, or what it scrolls or the view of it changes its length while it
    * shows: where it says how it stands (`inset`, `lead`, `aside`), worked out no oftener than that. */
  private[component] var standing: () => Unit = () => ()
  private var stood = false

  // where the scroll is, as last told, and whether it is on and runs back from the far end (a rail from the right)
  private var offset = 0.0
  private var content = 0.0
  private var view = 0.0
  private var on = true
  private var reversed = false
  // dragged, lingering after a scroll, and the pointer over what it scrolls
  private var dragged = false
  private var lingering = false
  private var lingers = 0
  private var thumbMade: Option[Container] = None
  private var trackMade: Option[Container] = None
  private val over = host.event.pointer.over
  over.attach(_ => layout())

  /** Where the scroll is now: `offset` along from its start, of `content` in all, `view` of it showing; off (`shown`
    * false) it never shows; `reversed`, it runs back from the far end (a rail in a right-to-left language). A change of
    * the offset (not while it is dragged) shows it for a moment. */
  def place(offset: Double, content: Double, view: Double, shown: Boolean = true, reversed: Boolean = false): Unit = {
    val moved = offset != this.offset
    if (content != this.content || view != this.view || (moved && !lingering && !dragged)) stood = false
    this.offset = offset
    this.content = content
    this.view = view
    this.on = shown
    this.reversed = reversed
    if (moved && !dragged) {
      lingering = true
      lingers += 1
      val mine = lingers
      Platform.after(0.9, () => if (mine == lingers) {
        lingering = false
        layout()
      })
    }
    layout()
  }

  /** Whether it is being dragged. */
  def dragging: Boolean = dragged

  /** Its handle, while it shows: None until first shown. */
  private[everyui] def thumbShown: Option[Container] = thumbMade.filter(_.visible())
  /** Its track, while it shows (only with `paging`). */
  private[everyui] def trackShown: Option[Container] = trackMade.filter(_.visible())

  private def furthest: Double = math.max(0.0, content - view)
  private def along: Double = math.max(0.0, view - inset - lead)
  private def at(e: PointerEvent): Double = if (vertical) e.y else e.x
  private def length: Double = math.max(24.0, math.min(along, along * view / math.max(1.0, content)))

  private def thumb: Container = thumbMade.getOrElse {
    // the track first, under the handle, and both at once
    val k = paging.map(_ => track)
    val t = new Container
    if (vertical) t.size.width @= 6.0 else t.size.height @= 6.0
    t.radius @= Theme.shape().of(3.0)
    t.backgroundColor := Theme.muted().withAlpha(0.45)
    t.event.pointer.down.attach(e => if (e.button == PointerEvent.PrimaryButton) {
      e.consume()
      val from = at(e)
      val was = offset
      val room = math.max(1.0, along - (if (vertical) t.size.height() else t.size.width()))
      dragged = true
      everyui.list.Pointers.track(m => {
        val moved = (at(m) - from) * furthest / room
        scrollTo(was + (if (reversed) -moved else moved))
      }, _ => {
        dragged = false
        layout()
      })
    })
    t.event.click.attach(_.consume())
    thumbMade = Some(t)
    host.children ++= k.toList :+ t
    t
  }

  // a clear strip along the edge, 10 thick, a press on which pages toward it
  private def track: Container = {
    val k = new Container
    if (vertical) k.size.width @= 10.0 else k.size.height @= 10.0
    k.event.pointer.down.attach(e => if (e.button == PointerEvent.PrimaryButton) {
      e.consume()
      thumbMade.foreach { t =>
        val start = if (vertical) t.absoluteTop else t.absoluteLeft
        val end = start + (if (vertical) t.size.height() else t.size.width())
        val where = at(e)
        val way = if (where < start) -1 else if (where >= end) 1 else 0
        if (way != 0) paging.foreach(f => f(if (reversed) -way else way))
      }
    })
    k.event.click.attach(_.consume())
    k.cursor @= "default"
    trackMade = Some(k)
    k
  }

  // laid out again once it has been, where something was heard meanwhile: Qt tells the pointer gone from `host` and
  // come back as a part of it is put in or shown under the pointer, in the middle of that
  private var laying = false
  private var again = false
  private def layout(): Unit = if (laying) again = true else {
    laying = true
    try {
      again = true
      while (again) {
        again = false
        lay()
      }
    } finally laying = false
  }

  private def lay(): Unit = {
    val wanted = on && furthest > 0.5 && (over() || dragged || lingering)
    if (!wanted) stood = false
    else if (!stood) {
      stood = true
      standing()
    }
    if (wanted || thumbMade.nonEmpty) {
      val t = thumb
      val long = length
      val share = if (furthest <= 0.0) 0.0 else math.max(0.0, math.min(1.0, offset / furthest))
      val start = lead + (if (reversed) 1.0 - share else share) * (along - long)
      if (vertical) {
        val left = if (Direction.rtl()) 2.0 + aside else host.size.width() - 8.0 - aside
        t.size.height @= long
        t.position.top @= start
        t.position.left @= left
        trackMade.foreach { k =>
          k.size.height @= along
          k.position.top @= lead
          k.position.left @= (if (Direction.rtl()) aside else host.size.width() - 10.0 - aside)
          k.visible @= wanted
        }
      }
      else {
        t.size.width @= long
        t.position.left @= start
        t.position.top @= host.size.height() - 8.0
        trackMade.foreach { k =>
          k.size.width @= along
          k.position.left @= lead
          k.position.top @= host.size.height() - 10.0
          k.visible @= wanted
        }
      }
      t.visible @= wanted
    }
  }
}

object ScrollBar {
  /** How much of the edge it lies along a bar takes: its handle, 6 thick and 2 in, and as much again clear of it. */
  private[component] val breadth: Double = 10.0

  /** Whether a scroll's own bar is drawn here: where a ScrollContainer shows one, which is the desktop (Qt and JavaFX,
    * which draw none for it) and the web but for a touch screen alone (a phone's bar lies over the content and fades);
    * not on Android, an Apple device or a television moved by a remote. */
  def drawn: Boolean = ScrollContainer.drawsThumb || ScrollContainer.drawsBar
}
