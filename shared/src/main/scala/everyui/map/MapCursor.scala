package everyui.map

import everyui.Color
import everyui.component.Container
import everyui.component.types.Semantics
import everyui.event.KeyEvent
import everyui.map.MapFeature.{ClusterFeature, MarkerFeature}
import everyui.render.{Gestures, Platform}
import reactify.*

/** The keys' way to what is on a map (`MapView`): one stop for Tab, after the map itself, that stands on one marker,
  * shape or cluster at a time and goes from each to the next in the app's `order`. It is never taken off the screen, so
  * the focus is not lost as what it stands on is drawn again, scrolled away or gathered into a cluster: it remembers
  * the app's key, and stands on whatever holds that key now. It takes no focus while the map has nothing to stand on. */
private[map] class MapCursor(map: MapView) extends Container {
  override def kind: String = "MapCursor"

  // what it can stand on at this zoom, in order, and which of them it is on
  private var stops: Vector[MapStop] = Vector.empty
  private var index = 0
  // the marker's or the shape's key it was last on, kept while the focus is elsewhere; and whether the focus comes to it
  // wherever it is, rather than to what is in view
  private var key = ""
  private var shape = false
  private var asked = false
  // what it says of where it stands: "" while the focus is elsewhere
  private val name = own(Var(""))
  private val opens = own(Var(false))
  private val current = own(Var(false))
  private var told = ""
  private var tells = 0

  size.width @= 1.0
  size.height @= 1.0
  radius @= 4.0
  borderWidth @= 2.0
  // (dark about white, not the theme's accent: the ground under it is the tiles', of any colour)
  borderColor := (if (focusShown()) Color.Black.withAlpha(0.8) else Color.Clear)
  private val inner = new Container
  inner.position.left @= 2.0
  inner.position.top @= 2.0
  inner.size.width := math.max(0.0, size.width() - 4.0)
  inner.size.height := math.max(0.0, size.height() - 4.0)
  inner.radius @= 3.0
  inner.borderWidth @= 2.0
  inner.borderColor := (if (focusShown()) Color.White else Color.Clear)
  Gestures.passThrough(inner.node)
  children += inner
  semantics := Semantics("button", label = if (name().isEmpty) MapWords.features else name(), current = current(),
    description = if (opens()) MapWords.opens else "")
  Gestures.passThrough(node)

  /** What it stands on, while it has the focus. */
  def at: Option[MapStop] = if (focused.get && index < stops.length) Some(stops(index)) else None

  /** The feature the app calls so remembered, to be stood on as the focus next comes: a click on it does so. With
    * `wherever`, the focus comes to it out of view too. */
  def remember(what: MapFeature, wherever: Boolean): Unit = {
    what match {
      case c: ClusterFeature => key = c.markers.headOption.map(_.key).getOrElse("")
      case f => key = f.key
    }
    shape = what match {
      case MarkerFeature(_) => false
      case ClusterFeature(_, _, _) => false
      case _ => true
    }
    asked = wherever
    if (focused.get) arrive()
  }

  /** `by` stops on (back, below 0): before the first, to the map itself; past the last, None, and the key goes on to
    * whatever is after the map. */
  def step(by: Int): Option[() => Unit] =
    if (stops.isEmpty || index + by >= stops.length) None
    else if (index + by < 0) Some(() => map.canvas.focus())
    else Some(() => stand(index + by))

  /** To the first stop, or the last. */
  def end(last: Boolean): Option[() => Unit] =
    if (stops.isEmpty) None else Some(() => stand(if (last) stops.length - 1 else 0))

  /** What is on the map was laid out again: found again among it. */
  def renew(): Unit = {
    val some = map.reachable
    // (the focus handed to the map itself before there is nothing here for it)
    if (!some && focused.get) map.canvas.focus()
    if (focusable.get != some) focusable @= some
    if (some && focused.get) {
      stops = map.stops
      val was = found
      if (was >= 0) index = was
      else {
        // what it was on is gone, or not drawn at this zoom: what comes in its place, one in view where any is
        index = math.max(0, math.min(stops.length - 1, index))
        if (!map.inView(stops(index))) {
          val near = firstInView
          if (near >= 0) index = near
        }
        keep()
      }
      say(soon = false)
    }
  }

  /** Drawn round what it stands on, where that is now. */
  def place(): Unit = at match {
    case Some(stop) =>
      val box = map.boxOf(stop)
      position.left @= box.x
      position.top @= box.y
      size.width @= box.width
      size.height @= box.height
    case None =>
      if (size.width.get != 1.0) size.width @= 1.0
      if (size.height.get != 1.0) size.height @= 1.0
  }

  private def arrive(): Unit = {
    stops = map.stops
    if (stops.nonEmpty) {
      val was = found
      val seen = if (was >= 0 && (asked || map.inView(stops(was)))) was else firstInView
      asked = false
      stand(if (seen >= 0) seen else math.max(0, was))
    }
  }

  private def stand(i: Int): Unit = {
    index = i
    keep()
    // (the view moved may lay the map out again, and find this again among it)
    map.reveal(stops(i), hold = true, animate = true)
    say(soon = true)
    place()
  }

  private def keep(): Unit = if (index < stops.length) {
    key = stops(index).keys.headOption.getOrElse("")
    shape = stops(index).isShape
  }

  // where among the stops the key remembered is, -1 for nowhere
  private def found: Int = {
    var i = 0
    while (i < stops.length && !stops(i).holds(key, shape)) i += 1
    if (i < stops.length) i else -1
  }

  private def firstInView: Int = {
    var i = 0
    while (i < stops.length && !map.inView(stops(i))) i += 1
    if (i < stops.length) i else -1
  }

  // its name brought up to date, and told to a screen reader where it changed: at once as the keys move it, and once it
  // has settled as a zoom gathers markers and parts them
  private def say(soon: Boolean): Unit = at.foreach { stop =>
    val words = stop.feature match {
      case ClusterFeature(_, markers, _) => MapWords.markers(markers.length)
      case f if f.label.nonEmpty => f.label
      case _ =>
        val own = map.wordsOf(stop)
        if (own.nonEmpty) own else if (stop.isShape) MapWords.shape else MapWords.marker
    }
    name @= words
    opens @= (stop.feature match {
      case ClusterFeature(_, _, _) => map.cluster().exists(_.zoomsIn)
      case _ => false
    })
    current @= map.isSelected(stop)
    tells += 1
    if (soon) tell()
    else if (words != told) {
      val mine = tells
      Platform.after(0.25, () => if (mine == tells && focused.get) tell())
    }
  }

  private def tell(): Unit = {
    told = name.get
    node.setActiveRow(node, () => name.get)
  }

  focused.attach { on =>
    if (on) arrive()
    else {
      name @= ""
      opens @= false
      current @= false
      told = ""
      place()
    }
  }

  // OK or Enter, or a screen reader's press: what a click on the feature does. A press on it without the focus, which a
  // reader may make, comes to it first
  event.click.attach { _ =>
    at match {
      case Some(stop) => map.pressed(stop)
      case None => focus()
    }
  }

  // its own keys, and of the map's all but the arrows: it zooms from here too
  override def keysFor(e: KeyEvent): Option[() => Unit] = map.featureKeys.find(e, map).orElse {
    if (everyui.event.Keys.isArrow(e.key)) None else map.canvas.keysFor(e)
  }
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  event.key.down.attach(e => keysFor(e).foreach(f => f()))
  override def keysListed: List[everyui.keymap.Command] = map.featureKeys.listed(map)
}
