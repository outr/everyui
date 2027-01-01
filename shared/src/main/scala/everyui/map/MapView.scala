package everyui.map

import everyui.{Color, Shadow}
import everyui.component.{Component, Container, IconButton, Link, TextView}
import everyui.component.types.Semantics
import everyui.event.Modifiers
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.keymap.Chord
import everyui.map.MapFeature.{ClusterFeature, ShapeFeature}
import everyui.render.Platform
import everyui.seam.{KeyCommand, Keys}
import everyui.spatial.Rect
import everyui.theme.Theme
import everyui.zoom.{ZoomCanvas, ZoomGrab, ZoomView}
import reactify.*

/** A map that pans and zooms, as OpenStreetMap's does: tiles from a tile server (`tiles`), polygons and lines in
  * latitude and longitude over them (`shapes`), and markers that keep their own size at every zoom (`markers`),
  * gathered into clusters where they crowd (`cluster`). It is drawn in Web Mercator (`WebMercator`) at zooms from
  * `minZoom` to `maxZoom` (0, the whole Earth in one tile, to 19, a street's doors), on a [[ZoomCanvas]] (`canvas`),
  * which moves it:
  *   - a drag, or one finger, pans, and so does the wheel; with `boxSelect` on, a drag with Shift held draws a box
  *     instead, heard as it lets go (`boxed`);
  *   - the wheel with Ctrl (Command on a Mac), a trackpad's pinch, two fingers, and the + and - buttons zoom, about
  *     where they are;
  *   - with the focus on it, the arrows pan and + and - zoom; on a remote Fast Forward and Rewind zoom and OK clicks
  *     the middle;
  *   - Tab from it (on a remote, Play/Pause) goes to what is on it: the markers, clusters and shapes that `hits`, one at
  *     a time in `order`, each brought into view and said by its `label`, the arrows from one to the next and Enter the
  *     same as a click (`featureKeys`, `focusFeature`);
  *   - the app: `setView` a place and a zoom, `fitBounds` a box, gliding there with `animate`.
  *
  * Where it looks is `center`, `zoom` and `bounds`, which follow it. A click is `clicked`, with the place and the
  * feature there (a marker, a shape, a cluster), and `hovered` follows the pointer; a feature with a `label` shows it
  * in a tip as the pointer rests on it (`tips`), and the one the app has picked is `selected`. In its corners are the
  * credit (`attribution`: the tiles' own, which OpenStreetMap's licence requires, or the app's line for the view), a
  * scale bar (`scaleBar`, metric or `imperial`), the provider's `mark`, the zoom buttons (`zoomButtons`), and the app's
  * `legend` in `legendCorner`. Where there is much of something is its `heat`, a smooth field under the shapes.
  *
  * {{{
  *   val map = new MapView
  *   map.size.width := panel.size.width()
  *   map.size.height @= 420.0
  *   map.tiles @= Some(TileSource.openStreetMap)
  *   map.shapes @= parcels.map(p => MapShape.polygon(p.id, p.ring, MapStyle(fill = Some(teal.withAlpha(0.35)),
  *     stroke = Some(teal)), label = p.name))
  *   map.markers @= wells.map(w => MapMarker.pin(w.id, w.at, label = w.name))
  *   map.clicked.attach(c => c.feature.foreach(f => open(f.key)))
  *   LatLngBounds.around(parcels.flatMap(_.ring)).foreach(b => map.fitBounds(b, 32.0))
  * }}}
  *
  * Tiles load only for what is in view and a little round it, nearest the middle first and a few at a time; one not
  * yet come shows the tile above it drawn larger, and one scrolled past before it was asked for is never asked for.
  * Shapes are drawn in pixels of the screen for the view and some way round it, and markers are made only as they come
  * into view, so a pan within that only moves them.
  *
  * Every platform draws all of it but a Roku, which draws the tiles, the markers that are
  * components (a `MapMarker.dot`, words, the app's own), and of the shapes and a pin only what rectangles can
  * (`everyui.draw.Block`). There and on an Apple TV it moves by the remote's keys. */
class MapView extends Container {
  override def kind: String = "MapView"

  /** The surface that pans and zooms, and takes the focus. */
  val canvas: ZoomCanvas = new ZoomCanvas

  /** Where the tiles come from; None draws none. */
  val tiles: Var[Option[TileSource]] = own(Var(None))
  /** The polygons and lines, drawn in order (the last on top). */
  val shapes: Var[Vector[MapShape]] = own(Var(Vector.empty))
  /** The markers, drawn in order over the shapes. */
  val markers: Var[Vector[MapMarker]] = own(Var(Vector.empty))
  /** How markers that crowd are gathered; None draws each. */
  val cluster: Var[Option[MapCluster]] = own(Var(None))
  /** What the app shows over a corner of the map (`legendCorner`): a key to its colours, a switch of layers. */
  val legend: Var[Option[Component]] = own(Var(None))
  val legendCorner: Var[MapCorner] = own(Var(MapCorner.TopLeft))
  /** The credit in the bottom right corner: the tiles' own (`TileSource.attribution`) unless the app says another, as a
    * provider whose line is different for each view asks. It is only words: no tile is let go or asked for again as it
    * changes. "" shows none.
    * {{{
    *   map.attribution := credits.lineFor(map.bounds(), map.zoom())
    * }}} */
  val attribution: Var[String] = own(Var(""))
  /** The tiles' provider's mark (Google's logo, Mapbox's), which many ask to be shown on the map: in the bottom left
    * corner at its own size, clear by 10 pixels at its sides and its top and 5 under it, the scale bar, a legend and the
    * credit laid out round it and nothing drawn over it. */
  val mark: Var[Option[Component]] = own(Var(None))
  /** What the mark is to a screen reader ("Google"); "" where the component says so itself (a picture's `alt`). */
  val markLabel: Var[String] = own(Var(""))
  /** The map's name to a screen reader: "Map", in the language in use, unless the app says what it is of. */
  val label: Var[String] = own(Var(""))
  /** The marker, or the shape, picked, by its key: drawn over its neighbours, found first under the pointer, never
    * gathered into a cluster, and said as the current one. Set by the app, it is brought into view (as soon as there is
    * one of that key), but not where it is set as `clicked` is heard, as that one is in view already. A click changes
    * nothing here: the app says what one picks.
    * {{{
    *   map.clicked.attach(c => map.selected @= c.feature.map(_.key))
    * }}} */
  val selected: Var[Option[String]] = own(Var(None))
  /** The order the keys go through the markers and the shapes in. */
  val order: Var[MapOrder] = own(Var(MapOrder.AsGiven))
  /** Where there is much of something, drawn as a smooth translucent field over the tiles; None draws none. */
  val heat: Var[Option[MapHeat]] = own(Var(None))
  /** Whether the + and - buttons show, in the top right corner. */
  val zoomButtons: Var[Boolean] = own(Var(true))
  /** Whether the scale bar shows, in the bottom left corner, and in feet and miles rather than metres. */
  val scaleBar: Var[Boolean] = own(Var(true))
  val imperial: Var[Boolean] = own(Var(false))
  /** Whether a feature's label shows as the pointer rests on it. */
  val tips: Var[Boolean] = own(Var(true))
  /** How far out and in the map goes. */
  val minZoom: Var[Double] = own(Var(0.0))
  val maxZoom: Var[Double] = own(Var(19.0))
  /** How far round the view tiles are loaded ahead of a pan, in pixels. */
  val tileMargin: Var[Double] = own(Var(128.0))
  /** How many tiles are on their way at once. */
  val tileLoads: Var[Int] = own(Var(6))
  /** How many tiles that came are kept, drawn or not, before the longest unused are let go. */
  val tileCache: Var[Int] = own(Var(256))
  /** How many markers' components that have left the view are kept, ready to come back. */
  val keep: Var[Int] = own(Var(300))
  /** How near a line the pointer finds it, in pixels of the screen. */
  val slop: Var[Double] = own(Var(4.0))

  /** A click on the map, or OK on it: the place, and what is there. */
  val clicked: Channel[MapClick] = Channel[MapClick]
  /** Whether a drag with Shift held draws a box (`boxed`) rather than panning: off by default. A drag without Shift
    * still pans and a click is still `clicked`; a finger never draws one. */
  val boxSelect: Var[Boolean] = own(Var(false))
  /** A box drawn with a shift-drag, where `boxSelect` is on, heard as the pointer lets go: what it covers, and the keys
    * held as it began. */
  val boxed: Channel[MapBox] = Channel[MapBox]
  /** How many of the tiles the view wants have failed and not come since: 0 where all is well. For a line that says the
    * map may be out of date, or a switch to another source. */
  val tileProblems: Val[Int] = own(Val(failed()))
  /** Each try at a tile that failed: which, how many times it has, what the server answered where the platform can tell
    * (`TileProblem.status`), and whether it will be asked for again. */
  val tileFailed: Channel[TileProblem] = Channel[TileProblem]
  /** The keys that go through the map's markers and shapes (`MapView.featureKeys`), for this map: rebound or unbound
    * here alone. */
  val featureKeys: Keys[MapView] = MapView.featureKeys.derive()
  /** What the pointer is over. */
  val hovered: Var[Option[MapFeature]] = own(Var(None))

  // how many wanted tiles have failed (`tileProblems`)
  private lazy val failed: Var[Int] = own(Var(0))

  /** The zoom the map is at (fractional between the whole ones). */
  val zoom: Val[Double] = own(Val(WebMercator.zoomOf(canvas.view().scale)))
  /** The place in the middle of the view. */
  val center: Val[LatLng] = own(Val {
    val v = canvas.view()
    WebMercator.toLatLng(v.x + size.width() / 2.0 / v.scale, v.y + size.height() / 2.0 / v.scale)
  })
  /** The box of the Earth in view. */
  val bounds: Val[LatLngBounds] = own(Val {
    val v = canvas.view()
    val nw = WebMercator.toLatLng(v.x, v.y)
    val se = WebMercator.toLatLng(v.x + size.width() / v.scale, v.y + size.height() / v.scale)
    LatLngBounds(se.lat, nw.lng, nw.lat, se.lng)
  })

  private val tileLayer = new TileLayer(this)
  private val heatLayer = new HeatLayer(this)
  private val shapeLayer = new ShapeLayer(this)
  private val markerLayer = new MarkerLayer(this)
  private val walker = new MapCursor(this)
  private var frame: Option[MapFrame] = None
  // what the app asked for before the map had a size, done once it has one
  private var pending: Option[() => Unit] = None
  // the legend over the map now, and the link round the credit (a Roku keeps no Option of an Option, which `changes`
  // would hold)
  private var legendShown: Option[Component] = None
  private var creditLink: Option[Link] = None
  // the key picked that is still to be brought into view, and whether a click is being heard (`selected`)
  private var sought: Option[String] = None
  private var hearing = false
  // a shift-drag box (`boxSelect`): where in the world the press was and the pointer is, and the keys held as it began
  private var boxFrom: Option[(Double, Double)] = None
  private var boxTo: Option[(Double, Double)] = None
  private var boxKeys: Modifiers = Modifiers(false, false, false, false)

  // its chrome's room (`Theme.density`): the zoom buttons' plate and where it sits, the room about the credit's and
  // the tip's words, and the margin the plate, the ruler and a legend keep from the edges; read as it is made
  private val plateWidth = Theme.density().of(36.0)
  private val plateHeight = Theme.density().of(68.0)
  private val plateInset = Theme.density().of(2.0)
  private val secondTop = Theme.density().of(34.0)
  private val plateRoom = Theme.density().of(46.0)
  private val margin = Theme.density().of(10.0)
  private val creditPadX = Theme.density().of(6.0)
  private val creditPadY = Theme.density().of(3.0)
  private val tipPadX = Theme.density().of(8.0)
  private val tipPadY = Theme.density().of(5.0)
  private val rulerGap = Theme.density().of(6.0)

  private val zoomIn = new IconButton(MaterialIcon.Add, Words("map.zoomIn"), () => zoomBy(1.0))
  private val zoomOut = new IconButton(MaterialIcon.Remove, Words("map.zoomOut"), () => zoomBy(-1.0))
  private val buttons = new Container {
    size.width @= plateWidth
    size.height @= plateHeight
    radius @= Theme.shape().corner(Theme.shape().button, 6.0)
    backgroundColor := Theme.surface()
    borderWidth @= 1.0
    borderColor := Theme.border()
    shadow @= Some(Theme.elevation().of(Shadow(0.0, 1.0, 4.0, Color.Black.withAlpha(0.25))))
  }
  private val credit = TextView.bound(attribution(),
    Theme.typeScale().size(Theme.typeScale().caption, 11.0), Theme.text())
  private val creditBox = new Container
  private val ruler = new ScaleBar
  private val markBox = new Container
  // how much of the bottom left corner the mark takes, or the margin what sits there keeps where there is none
  private val foot = own(Val {
    if (mark().nonEmpty) markBox.size.height() + MapView.markUnder + MapView.markClear else margin
  })
  private val tipWords = TextView("", Theme.typeScale().size(Theme.typeScale().small, 12.0), Theme.text())
  private val tip = new Container {
    radius @= Theme.shape().corner(Theme.shape().overlay, 4.0)
    backgroundColor := Theme.raised()
    shadow @= Some(Theme.elevation().of(Shadow(0.0, 2.0, 6.0, Color.Black.withAlpha(0.3))))
    visible @= false
  }
  // the box a shift-drag draws (`boxSelect`), over the map while it is drawn
  private val selection = new Container {
    borderWidth @= 1.0
    borderColor := Theme.accent()
    backgroundColor := Theme.accent().withAlpha(0.15)
    visible @= false
  }

  canvas.autoFit @= false
  canvas.extent @= Some(Rect(0.0, 0.0, WebMercator.size, WebMercator.size))
  canvas.size.width := size.width()
  canvas.size.height := size.height()
  canvas.minScale := WebMercator.scaleOf(minZoom())
  canvas.maxScale := WebMercator.scaleOf(maxZoom())
  canvas.backgroundColor := Theme.surface()
  canvas.layer.children ++= List[Component](tileLayer.layer, heatLayer.drawing, shapeLayer.drawing,
    markerLayer.layer)
  canvas.children += walker
  // on a remote, which has no Tab, a key of its own between the map and what is on it (`featureKeys` has the way back)
  canvas.keys.add(new KeyCommand[ZoomCanvas.KeyCtx]("map.toFeatures", () => Words("map.toFeatures"),
    List(Chord.parse("MediaPlayPause")), _ => if (reachable) Some(() => walker.focus()) else None,
    () => Platform.remoteNavigation()))

  attribution := tiles().map(_.attribution).getOrElse("")
  label := MapWords.map
  semantics := Semantics("group", label = label())
  canvas.semantics := Semantics("application", label = label())

  zoomIn.position.left @= plateInset
  zoomIn.position.top @= plateInset
  zoomOut.position.left @= plateInset
  zoomOut.position.top @= secondTop
  buttons.children ++= List(zoomIn, zoomOut)
  buttons.position.left := size.width() - plateRoom
  buttons.position.top @= margin
  buttons.visible := zoomButtons()

  credit.position.left @= creditPadX
  credit.position.top @= creditPadY
  creditBox.size.width := credit.size.width() + creditPadX * 2.0
  creditBox.size.height := credit.size.height() + creditPadY * 2.0
  creditBox.backgroundColor := Theme.surface().withAlpha(0.8)
  creditBox.position.left := size.width() - creditBox.size.width()
  creditBox.position.top := size.height() - creditBox.size.height()
  creditBox.visible := attribution().nonEmpty
  // a long line wraps, clear of the mark, and of the scale bar where that leaves it room
  credit.maxWidth := {
    val whole = size.width() - creditPadX * 2.0
    val marked = if (mark().nonEmpty) markBox.size.width() + MapView.markClear * 2.0 else 0.0
    val ruled = if (scaleBar()) math.max(marked, MapView.rulerMost + margin * 2.0) else marked
    if (whole - ruled >= 160.0) whole - ruled else math.max(80.0, whole - marked)
  }
  tiles.attach { t =>
    // the words out of what held them before they go into what holds them now
    creditBox.children @= Vector.empty
    creditLink.foreach { l =>
      l.children -= credit
      l.dispose()
    }
    creditLink = t.flatMap(_.link).map(href => Link(href, newTab = true)(credit))
    creditBox.children @= Vector(creditLink.getOrElse(credit))
  }
  creditBox.children += credit

  ruler.position.left @= margin
  ruler.position.top := size.height() - ruler.size.height() - foot()
  ruler.visible := scaleBar()

  markBox.size.width := mark().map(_.size.width()).getOrElse(0.0)
  markBox.size.height := mark().map(_.size.height()).getOrElse(0.0)
  markBox.position.left @= MapView.markClear
  markBox.position.top := size.height() - markBox.size.height() - MapView.markUnder
  markBox.visible := mark().nonEmpty
  markBox.semantics := (if (markLabel().isEmpty) Semantics() else Semantics("group", label = markLabel()))
  mark.attach(now => markBox.children @= now.toVector)

  tipWords.position.left @= tipPadX
  tipWords.position.top @= tipPadY
  tip.size.width := tipWords.size.width() + tipPadX * 2.0
  tip.size.height := tipWords.size.height() + tipPadY * 2.0
  tip.children += tipWords

  children ++= List[Component](canvas, selection, ruler, creditBox, buttons, tip, markBox)

  // ---- where it looks ----

  /** The view moved to `at`, at `zoom` (held within `minZoom` and `maxZoom`), gliding there with `animate`. Asked
    * before the map has a size, it is done as soon as it has one. */
  def setView(at: LatLng, zoom: Double, animate: Boolean = false): Unit = whenSized { () =>
    val (x, y) = WebMercator.toWorld(at)
    lookAt(x, y, zoom, animate)
  }

  /** The view fitted round `box`, with `padding` pixels to spare on every side, as close as `maxZoom` allows (a single
    * place is shown at it). */
  def fitBounds(box: LatLngBounds, padding: Double = 24.0, animate: Boolean = true): Unit = whenSized { () =>
    val z = WebMercator.zoomToFit(box, size.width(), size.height(), padding, minZoom(), maxZoom())
    val world = WebMercator.boxOf(box)
    lookAt(world.centerX, world.centerY, z, animate)
  }

  /** Zoomed in (or, below 0, out) by `levels`, about the middle, to the nearest whole zoom. */
  def zoomBy(levels: Double): Unit =
    lookAt(canvas.view().x + size.width() / 2.0 / canvas.view().scale,
      canvas.view().y + size.height() / 2.0 / canvas.view().scale, math.floor(zoom() + levels + 0.5), animate = true)

  /** Where `p` is on the map, in its own pixels from its top left. */
  def toScreen(p: LatLng): (Double, Double) = {
    val (x, y) = WebMercator.toWorld(p)
    canvas.toScreen(x, y)
  }

  /** The place at `x`, `y` of the map (its own pixels). */
  def toLatLng(x: Double, y: Double): LatLng = {
    val (wx, wy) = canvas.toWorld(x, y)
    WebMercator.toLatLng(wx, wy)
  }

  /** What is at `x`, `y` of the map (its own pixels): the topmost marker or cluster there, or else the topmost shape
    * (inside a polygon, or within `slop` pixels of a line) that `hits`. */
  def featureAt(x: Double, y: Double): Option[MapFeature] = frame.flatMap { _ =>
    markerLayer.hit(x - canvas.layer.position.left(), y - canvas.layer.position.top()).orElse {
      val (wx, wy) = canvas.toWorld(x, y)
      shapeLayer.hit(wx, wy, 1.0 / canvas.view().scale, slop(), zoom()).map(s => ShapeFeature(s))
    }
  }

  // ---- what the keys come to ----

  /** The focus to the marker or the shape the app calls `key`, brought into view, or, with none, to what the keys were
    * last on or the first in view. Whether there is one the keys can come to at the zoom shown; where there is not,
    * nothing moves. */
  def focusFeature(key: String = ""): Boolean =
    if (key.isEmpty) {
      if (reachable) walker.focus()
      reachable
    }
    else stops.find(s => s.keys.contains(key)) match {
      case Some(stop) =>
        walker.remember(stop.feature match {
          case c: ClusterFeature => c.markers.find(_.key == key).map(m => MapFeature.MarkerFeature(m)).getOrElse(c)
          case f => f
        }, wherever = true)
        walker.focus()
        true
      case None => false
    }

  /** What the keys are on, while they are on a marker, a shape or a cluster (`focusFeature`). */
  def focusedFeature: Option[MapFeature] = walker.at.map(_.feature)

  private[map] def stepFeature(by: Int): Option[() => Unit] = walker.step(by)
  private[map] def endFeature(last: Boolean): Option[() => Unit] = walker.end(last)

  // for the cursor: what it can stand on now, in order, and whether there is anything
  private[map] def stops: Vector[MapStop] =
    MapOrder.sorted(markerLayer.stops ++ shapeLayer.stops(zoom()), order(), canvas.view().scale)
  private[map] def reachable: Boolean = markerLayer.reachable || shapeLayer.reachable(zoom())
  private[map] def wordsOf(stop: MapStop): String = if (stop.isShape) "" else markerLayer.wordsOf(stop.spot)
  private[map] def isSelected(stop: MapStop): Boolean = stop.feature match {
    case ClusterFeature(_, _, _) => false
    case f => selected().contains(f.key)
  }

  // whether any of it is in the view: a marker's own point
  private[map] def inView(stop: MapStop): Boolean = {
    val v = canvas.view()
    stop.box.right >= v.x && stop.box.bottom >= v.y && stop.box.x <= v.x + size.width() / v.scale &&
      stop.box.y <= v.y + size.height() / v.scale
  }

  // where it is on the canvas, in its pixels, with a little to spare and big enough to see; a shape's within the view
  private[map] def boxOf(stop: MapStop): Rect = {
    val drawn = if (stop.isShape) None else markerLayer.boxOf(stop.spot).map(b =>
      Rect(b.x + canvas.layer.position.left(), b.y + canvas.layer.position.top(), b.width, b.height))
    val box = drawn.getOrElse {
      val (x1, y1) = canvas.toScreen(stop.box.x, stop.box.y)
      val (x2, y2) = canvas.toScreen(stop.box.right, stop.box.bottom)
      if (stop.isShape) {
        val left = math.max(5.0, math.min(size.width() - 5.0, x1))
        val top = math.max(5.0, math.min(size.height() - 5.0, y1))
        Rect(left, top, math.max(0.0, math.min(size.width() - 5.0, x2) - left),
          math.max(0.0, math.min(size.height() - 5.0, y2) - top))
      }
      else Rect(x1, y1, 0.0, 0.0)
    }
    val w = math.max(24.0, box.width + 6.0)
    val h = math.max(24.0, box.height + 6.0)
    Rect(box.centerX - w / 2.0, box.centerY - h / 2.0, w, h)
  }

  // a marker measured itself, and was placed again
  private[map] def placed(spot: String): Unit = if (walker.at.exists(_.spot == spot)) walker.place()

  // the view moved, if it must be, until `stop` is drawn and in it: at a zoom that draws it, and a shape all of it, from
  // further out if need be. Where it is in view already nothing moves, and with `hold` a glide under way stops there
  private[map] def reveal(stop: MapStop, hold: Boolean, animate: Boolean): Unit = {
    val v = canvas.view()
    val w = size.width()
    val h = size.height()
    val far = stop.until.map(u => math.min(zoom(), u - 0.01)).getOrElse(zoom())
    val z = math.max(minZoom(), math.min(maxZoom(), math.max(stop.from, far)))
    val s = WebMercator.scaleOf(z)
    val same = math.abs(z - zoom()) < 1e-6
    val room = if (stop.isShape) 0.0 else math.min(48.0, math.min(w, h) / 4.0)
    val left = (stop.box.x - v.x) * v.scale
    val top = (stop.box.y - v.y) * v.scale
    val right = (stop.box.right - v.x) * v.scale
    val bottom = (stop.box.bottom - v.y) * v.scale
    if (same && left >= room && top >= room && right <= w - room && bottom <= h - room) {
      if (hold) canvas.moveTo(v)
    }
    else {
      val roomX = math.max(1.0, w - 48.0)
      val roomY = math.max(1.0, h - 48.0)
      val over = math.max(stop.box.width * s / roomX, stop.box.height * s / roomY)
      lookAt(stop.box.centerX, stop.box.centerY, if (over > 1.0) math.max(stop.from, z - WebMercator.zoomOf(over)) else z,
        animate)
    }
  }

  // what is `selected` brought into view, once there is a size and something of that key
  private def seek(animate: Boolean): Unit = if (size.width() > 0.0 && size.height() > 0.0) sought.foreach { key =>
    markerLayer.stop(key).orElse(shapeLayer.stop(key)).foreach { stop =>
      sought = None
      reveal(stop, hold = false, animate = animate)
    }
  }

  // for a look (the specs): how many shapes the view draws, and markers and clusters it shows; how many tiles are known
  // (come, failed, on their way or waiting), on their way or waiting, and drawn now
  private[everyui] def drawnShapes: Int = shapeLayer.drawn
  private[everyui] def shownMarkers: Int = markerLayer.showing
  private[everyui] def tilesHeld: Int = tileLayer.held
  private[everyui] def tilesInFlight: Int = tileLayer.inFlight
  private[everyui] def tilesWaiting: Int = tileLayer.waiting
  private[everyui] def markersMade: Int = markerLayer.madeCount
  private[everyui] def tilesDrawn: Vector[MapTile] = tileLayer.drawn
  private[everyui] def heatWorked: Int = heatLayer.worked
  private[everyui] def heatDrawn: everyui.draw.Drawing = heatLayer.drawing

  // the tile layer's: how many wanted tiles have failed
  private[map] def failing(n: Int): Unit = if (failed.get != n) failed @= n

  private def lookAt(x: Double, y: Double, z: Double, animate: Boolean): Unit = {
    val s = WebMercator.scaleOf(math.max(minZoom(), math.min(maxZoom(), z)))
    canvas.moveTo(ZoomView(x - size.width() / 2.0 / s, y - size.height() / 2.0 / s, s), animate)
  }

  private def whenSized(f: () => Unit): Unit =
    if (size.width() > 0.0 && size.height() > 0.0) f()
    else pending = Some(f)

  // ---- what is drawn ----

  private def refresh(): Unit = {
    val w = size.width()
    val h = size.height()
    if (w > 0.0 && h > 0.0) {
      pending.foreach { f =>
        pending = None
        f()
      }
      val v = canvas.view()
      val s = v.scale
      val z = WebMercator.zoomOf(s)
      val sight = Rect(v.x, v.y, w / s, h / s)
      // a pan within the frame moves it; a zoom, or a pan past it, lays out a new one round the view
      var laid = false
      val f = frame match {
        case Some(f) if f.scale == s && f.world.contains(sight.x, sight.y) &&
          f.world.contains(sight.right, sight.bottom) => f
        case _ =>
          val spare = math.max(w, h) / 2.0
          val fresh = MapFrame(v.x - spare / s, v.y - spare / s, s, w + spare * 2.0, h + spare * 2.0)
          frame = Some(fresh)
          shapeLayer.render(fresh, z)
          markerLayer.place(fresh, z)
          laid = true
          fresh
      }
      canvas.layer.position.left @= math.floor((f.x - v.x) * s + 0.5)
      canvas.layer.position.top @= math.floor((f.y - v.y) * s + 0.5)
      tileLayer.update(f, sight, z)
      heatLayer.update(f, sight, z)
      val middle = WebMercator.lat(v.y + h / 2.0 / s)
      ruler.show(WebMercator.metersPerPixel(middle, z), imperial())
      if (laid) walker.renew()
      walker.place()
      // (last, as it may move the view, and so come here again)
      if (sought.nonEmpty) seek(animate = false)
    }
  }

  private def redraw(): Unit = {
    frame = None
    refresh()
  }

  // the corner the legend sits in, clear of what else is there
  private def placeLegend(c: Component): Unit = {
    c.position.left := {
      if (legendCorner().right) size.width() - c.size.width() - margin -
        (if (!legendCorner().bottom && zoomButtons()) plateRoom else 0.0)
      else margin
    }
    c.position.top := {
      if (legendCorner().bottom) size.height() - c.size.height() - (
        if (legendCorner().right) margin + creditBox.size.height()
        else foot() + (if (scaleBar()) ruler.size.height() + rulerGap else 0.0))
      else margin
    }
  }

  // ---- the pointer ----

  private def hover(x: Double, y: Double): Unit = {
    val now = featureAt(x, y)
    if (now.map(_.key) != hovered().map(_.key)) hovered @= now
    canvas.cursor @= (if (now.nonEmpty) "pointer" else "default")
    now.map(_.label).filter(_.nonEmpty) match {
      case Some(words) if tips() && !Platform.remoteNavigation() =>
        tipWords.content @= words
        tip.position.left @= math.max(0.0, math.min(size.width() - tip.size.width(), x + 14.0))
        tip.position.top @= (if (y + 20.0 + tip.size.height() > size.height()) y - tip.size.height() - 8.0 else y + 20.0)
        tip.visible @= true
      case _ => tip.visible @= false
    }
  }

  canvas.event.pointer.down.attach { _ =>
    // a press on the map gives it the keys, as a map on a page takes them
    if (!canvas.focused()) canvas.focus()
    tip.visible @= false
  }
  canvas.event.pointer.move.attach { e =>
    if (!canvas.pressing) hover(e.x - canvas.absoluteLeft, e.y - canvas.absoluteTop)
  }
  canvas.event.pointer.leave.attach { _ =>
    hovered @= None
    tip.visible @= false
  }
  canvas.clicked.attach { p =>
    val (x, y) = canvas.toScreen(p.x, p.y)
    val feature = featureAt(x, y)
    // the keys go on from what was clicked, if they come to it next
    feature.foreach(f => walker.remember(f, wherever = false))
    press(MapClick(WebMercator.toLatLng(p.x, p.y), feature, p.modifiers))
  }

  // Enter on what the keys are on: a click on it, at the marker's place, or the middle of a shape's box
  private[map] def pressed(stop: MapStop): Unit =
    press(MapClick(WebMercator.toLatLng(stop.box.centerX, stop.box.centerY), Some(stop.feature),
      Modifiers(false, false, false, false)))

  // a click told to the app, and a cluster opened
  private def press(click: MapClick): Unit = {
    hearing = true
    try clicked @= click finally hearing = false
    click.feature match {
      case Some(c: ClusterFeature) => cluster().filter(_.zoomsIn).foreach { settings =>
        val z = WebMercator.zoomToFit(c.bounds, size.width(), size.height(), 48.0, minZoom(),
          math.min(maxZoom(), settings.until))
        val world = WebMercator.boxOf(c.bounds)
        lookAt(world.centerX, world.centerY, math.max(z, zoom() + 1.0), animate = true)
      }
      case _ => ()
    }
  }

  // a press with Shift held, where `boxSelect` is on and it is no finger, draws a box in place of a pan: it follows the
  // pointer once the press is a drag, and is heard (`boxed`) as the pointer lets go; one that never moved is a click
  canvas.grab = (wx, wy) => canvas.press.filter(p => boxSelect() && p.shift && !p.finger).map { p =>
    boxFrom = Some((wx, wy))
    boxTo = None
    boxKeys = p.modifiers
    ZoomGrab((mx, my) => boxMoved(mx, my), () => boxDropped())
  }

  // the box's far corner where the pointer is (in the world), drawn between it and where the press was, in the map's
  // own pixels
  private def boxMoved(mx: Double, my: Double): Unit = boxFrom.foreach { case (ax, ay) =>
    boxTo = Some((mx, my))
    val (x1, y1) = canvas.toScreen(ax, ay)
    val (x2, y2) = canvas.toScreen(mx, my)
    selection.position.left @= math.min(x1, x2)
    selection.position.top @= math.min(y1, y2)
    selection.size.width @= math.abs(x2 - x1)
    selection.size.height @= math.abs(y2 - y1)
    selection.visible @= true
  }

  // the pointer let go: the box drawn is heard, where the press became a drag
  private def boxDropped(): Unit = {
    selection.visible @= false
    boxFrom.foreach { case (ax, ay) =>
      boxTo.foreach { case (bx, by) =>
        val a = WebMercator.toLatLng(ax, ay)
        val b = WebMercator.toLatLng(bx, by)
        boxed @= MapBox(LatLngBounds(math.min(a.lat, b.lat), math.min(a.lng, b.lng), math.max(a.lat, b.lat),
          math.max(a.lng, b.lng)), boxKeys)
      }
    }
    boxFrom = None
    boxTo = None
  }

  canvas.view.attach(_ => refresh())
  size.width.attach(_ => redraw())
  size.height.attach(_ => redraw())
  tiles.attach(_ => refresh())
  shapes.attach { s =>
    shapeLayer.set(s)
    redraw()
  }
  markers.attach { m =>
    markerLayer.set(m)
    redraw()
  }
  cluster.attach { _ =>
    // what the clusters were made with may have changed
    markerLayer.set(markers())
    redraw()
  }
  imperial.attach(_ => refresh())
  heat.attach { h =>
    heatLayer.set(h)
    refresh()
  }
  order.attach(_ => walker.renew())
  selected.attach { now =>
    sought = None
    redraw()
    if (!hearing) {
      sought = now
      seek(animate = true)
    }
  }
  legend.attach { now =>
    legendShown.foreach(c => children -= c)
    legendShown = now
    now.foreach { c =>
      placeLegend(c)
      // (under the mark, which nothing covers)
      children @= children().filterNot(_ eq markBox) :+ c :+ markBox
    }
  }

  /** The tiles, and the markers' components, let go with it. */
  override def dispose(): Unit = {
    tileLayer.end()
    markerLayer.set(Vector.empty)
    super.dispose()
  }
}

object MapView {
  // the room a provider's mark keeps about it, at its sides and top and under it, and the most the scale bar takes
  private[map] val markClear = 10.0
  private[map] val markUnder = 5.0
  private[map] val rulerMost = 108.0

  private def command(id: String, word: String, chords: String*)(run: MapView => Option[() => Unit],
    when: () => Boolean = KeyCommand.everywhere): KeyCommand[MapView] =
    new KeyCommand[MapView](id, () => Words(word), chords.toList.map(Chord.parse), run, when)

  private val pointed: () => Boolean = () => !Platform.remoteNavigation()

  /** Every map's keys on its markers and shapes (`everyui.seam.Keys`), heard while the focus is on one: Right and Left to
    * the next and the one before ("map.next", "map.previous", the other way about in a language read from the right), and
    * Down and Up too but on a remote ("map.down", "map.up"), where they leave the map; Home and End to the first and the
    * last ("map.first", "map.last"); and a remote's Play/Pause back to the map itself ("map.toMap"). Before the first is
    * the map itself, and past the last the key goes on to what is after the map. */
  val featureKeys: Keys[MapView] = Keys[MapView](
    command("map.next", "keys.next", "ArrowRight")(m => m.stepFeature(if (Direction.rtl()) -1 else 1)),
    command("map.previous", "keys.previous", "ArrowLeft")(m => m.stepFeature(if (Direction.rtl()) 1 else -1)),
    command("map.down", "keys.next", "ArrowDown")(m => m.stepFeature(1), pointed),
    command("map.up", "keys.previous", "ArrowUp")(m => m.stepFeature(-1), pointed),
    command("map.first", "keys.first", "Home")(m => m.endFeature(last = false)),
    command("map.last", "keys.last", "End")(m => m.endFeature(last = true)),
    command("map.toMap", "map.toMap", "MediaPlayPause")(m => Some(() => m.canvas.focus()),
      () => Platform.remoteNavigation()))
}
