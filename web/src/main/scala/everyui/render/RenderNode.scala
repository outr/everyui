package everyui.render

import org.scalajs.dom
import org.scalajs.dom.html
import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.event.PointerKind

import scala.scalajs.js

/** **The one invention.** The abstract render node, DOM edition.
  *
  * Signature-for-signature the same as its Roku, Android and JavaFX twins
  * (`roku/`, `android/`, `desktop/` …/everyui/render/RenderNode.scala) — that parallel IS the seam.
  * The shared `Component`/`Label` name only this type, and each backend's
  * source root supplies it at compile time.
  *
  * This backend is REAL Scala.js over the live DOM, not a lighter emission: the
  * web tier's whole argument (DESIGN.md) is that the browser's own semantics —
  * autofill, IME, text selection, find-in-page, the a11y tree — are worth
  * keeping, and that argument only holds if the web backend is genuinely the
  * DOM. It is also why the web project builds with scala-cli rather than sbt:
  * Scala.js has no sbt 2 plugin.
  */
class RenderNode(val el: html.Element) {
  def getText(): String = el.textContent
  /** The words, written into the text node already there where they are one (a clock's seconds, a count), so a change
    * makes no node of the page's; otherwise as the element's whole content. */
  def setText(text: String): Unit = {
    counted("text", text)
    drawnRuns = Nil
    if (text.isEmpty || !RenderNode.reworded(el, text)) el.textContent = text
  }

  // a write to the page, counted where `PerfCounters` counts: whether it wrote what this last wrote there
  private def counted(property: String, value: String): Unit = if (everyui.perf.PerfCounters.on) {
    val d = el.asInstanceOf[js.Dynamic]
    val had = d.selectDynamic("__everyuiWrote")
    val book = if (js.isUndefined(had)) {
      val made = js.Dictionary[String]()
      d.updateDynamic("__everyuiWrote")(made)
      made
    } else had.asInstanceOf[js.Dictionary[String]]
    val same = book.get(property).contains(value)
    // named, for a read after it, with whether it was to a node off the page (laid out as it is lent to the page to
    // be read)
    val what = if (WebFeatures.connected(el)) property else property + " off the page"
    if (property == "text") everyui.perf.PerfCounters.wroteText(same, what)
    else everyui.perf.PerfCounters.wrote(same, what)
    book(property) = value
  }

  def getX(): Double = px(styleOf("left"))
  def setX(x: Double): Unit = {
    counted("left", x.toString)
    styled("left", x.toString + "px")
    WebHover.changed(el)
  }

  def getY(): Double = px(styleOf("top"))
  def setY(y: Double): Unit = {
    counted("top", y.toString)
    styled("top", y.toString + "px")
    WebHover.changed(el)
  }

  // What changes nothing of its size (its place, its colours, how opaque, its corners), written to a node hidden
  // (`setVisible`; not one laid out to be measured, `setLaidOutHidden`), is kept and written once as it shows: the
  // browser has no box for it, and a row's hidden badge, time and buttons took hundreds of such writes in a workspace
  // switch. What decides its size (its words, its face, its width) is written at once, so it measures as it is.
  private var held: js.Dictionary[String] = null
  private def styled(property: String, value: String): Unit =
    if (hiddenNow && !laidOut) {
      if (held == null) held = js.Dictionary[String]()
      held(property) = value
    }
    else {
      if (held != null) held -= property
      el.style.setProperty(property, value)
    }
  // a property as it is, or as it will be once shown; "" where it is not set (Chromium before 39 says null, as webOS 3
  // does: a position's left read back before it was written broke NaboTV's first screen there)
  private def styleOf(property: String): String =
    if (held != null && held.contains(property)) held(property)
    else Option(el.style.getPropertyValue(property)).getOrElse("")
  // what was kept while it was hidden, written as it shows
  private def unheld(): Unit = if (held != null) {
    val kept = held
    held = null
    kept.foreach { case (p, v) => el.style.setProperty(p, v) }
  }

  /** Radians, clockwise, about the node's own centre — the DOM's `rotate()`
    * is already centre-pivoted by default (`transform-origin: 50% 50%`). */
  def getRotation(): Double = rotation
  def setRotation(radians: Double): Unit = {
    rotation = radians
    transform()
    if (radians != 0.0) {
      cutExactly()
      el.parentElement match {
        case box: html.Element => cutAround(box)
        case _ => ()
      }
    }
  }

  // What cuts around something small that is turned (a Ring's window, seeing only the half ring that turns into it) cuts
  // at its exact edges by `clip-path` too, as what cuts inside it does (`cutExactly`): `overflow` snapped the window's
  // edge on the pie's middle to a whole pixel, so an 11 px pie drawn 1.1 times larger, as Voidcraft's rail hangs it past
  // a tile's corner (its middle 0.05 of a pixel along), showed up to a pixel less of its lit part beside the middle, and
  // lit 0.05 next to none of it. Where it starts to cut (`setClip`), where what turns is put in it (`append`), and where
  // what is in it turns.
  private def cutAround(box: html.Element): Unit = if (box.style.overflow == "hidden" && WebFeatures.clipPath.nonEmpty) {
    val (w, h) = (px(box.style.width), px(box.style.height))
    if (w > 0.0 && h > 0.0 && w <= 256.0 && h <= 256.0) {
      box.style.overflow = ""
      box.style.setProperty(WebFeatures.clipPath, "inset(0px)")
    }
  }

  // what cuts inside it (`setClip`), where it is small (256 px at most) and turned, as a Ring's half ring cut to its half
  // is: cut at the box's exact edges by `clip-path`, smoothly, rather than by `overflow`, which the browser snaps to whole
  // pixels as it does not the turned content (an 11 px pie's half reached half a pixel past its middle, a sliver of it
  // lit down the middle below the centre while the pie was lit less than half of the way), as the Qt layer cuts there
  // (`cutAround`). Once, as it first turns; an engine without clip-path keeps the cut it had.
  private var cutExact = false
  private def cutExactly(): Unit = {
    val (w, h) = (px(el.style.width), px(el.style.height))
    if (!cutExact && w > 0.0 && h > 0.0 && w <= 256.0 && h <= 256.0 && WebFeatures.clipPath.nonEmpty) {
      cutExact = true
      val inside = el.querySelectorAll("*")
      var i = 0
      while (i < inside.length) {
        inside(i) match {
          case e: html.Element if e.style.overflow == "hidden" =>
            e.style.overflow = ""
            e.style.setProperty(WebFeatures.clipPath, "inset(0px)")
          case _ => ()
        }
        i += 1
      }
    }
  }

  /** Drawn larger or smaller about its own centre, which is what the browser scales about by default. */
  def setScale(factor: Double): Unit = {
    scaled = factor
    transform()
  }

  private var scaled: Double = 1.0
  private def transform(): Unit = {
    turning(rotation != 0.0 || scaled != 1.0, turnedMoving)
    counted("transform", rotation.toString + " " + scaled.toString)
    // (the app's root keeps the size it is drawn at first, where that is a transform: `Platform.setUiScale`)
    val drawn = if (el.id == "app") RenderNode.rootScale else ""
    el.style.transform = drawn + "rotate(" + rotation.toString + "rad) scale(" + scaled.toString + ")"
    WebHover.changed(el)
  }

  def setFontSize(size: Double): Unit = {
    counted("font-size", size.toString)
    el.style.fontSize = size.toString + "px"
  }

  /** `"#rrggbb"`. */
  def setColor(hex: String): Unit = {
    counted("color", hex)
    textColor = WebFeatures.colour(hex)
    if (!textFilled) styled("color", textColor)
    // a field keeps its colour through the browser's autofill look, which would paint its words in its own
    if (el.isInstanceOf[html.Input] || el.isInstanceOf[html.TextArea]) el.style.setProperty("--everyui-fill", textColor)
  }

  /** A bundled face (index.html's `@font-face` rules): family, CSS weight,
    * size in pixels. The line box is the shared one (everyui.font.Face), not
    * the browser's `line-height: normal`, so text is the same height on every
    * backend. */
  def setFont(family: String, weight: Int, size: Double): Unit = {
    // (the family and the weight written only as they change: words given a size after the defaults wrote both again)
    val faces = if (family.nonEmpty) RenderNode.families(family) else ""
    if (family.nonEmpty && faces != familyWritten) {
      el.style.fontFamily = faces
      familyWritten = faces
    }
    guessFont = weight.toString + " " + size.toString + "px " + faces
    guessDefault = family.isEmpty
    if (weight != weightWritten) {
      el.style.fontWeight = weight.toString
      weightWritten = weight
    }
    el.style.fontSize = size.toString + "px"
    el.style.lineHeight = Faces(family, weight).lineHeight(size).toString + "px"
  }
  // the family and the weight `setFont` last wrote
  private var familyWritten = ""
  private var weightWritten = -1

  /** The laid-out size in pixels (text is measured with its real font), shown or not: a component keeps its size out
    * of sight, as it does on every other backend. */
  def getWidth(): Double =
    if (!onPage && RenderNode.movable(el)) RenderNode.offPage(el)._1
    else {
      val r = box()
      if (transformed(r)) laidOut(horizontal = true) else r.width / RenderNode.drawnAt
    }
  /** How wide the words are whole, whatever width the element is given: what they take of the line, past it if they run
    * on (`scrollWidth`), read where it is in the page. */
  def textWidth(): Double = if (onPage) {
    everyui.perf.PerfCounters.read()
    el.scrollWidth / RenderNode.drawnAt
  } else getWidth()
  /** Its width and height, read together: a node out of the page lent to it once for both, where reading each laid
    * the page out for each (the words of a screen being built, read as its rows are laid out). */
  def getSize(): (Double, Double) =
    if (!onPage && RenderNode.movable(el)) RenderNode.offPage(el)
    else (getWidth(), getHeight())
  def getHeight(): Double =
    if (!onPage && RenderNode.movable(el)) RenderNode.offPage(el)._2
    else {
      val r = box()
      if (transformed(r)) laidOut(horizontal = false) else r.height / RenderNode.drawnAt
    }
  /** Whether it is in the page: a node that is not (a screen being built, before it arrives) has no box, and is
    * measured at once, on its own, out of sight (`RenderNode.offPage`), rather than with the turn's batch of reads
    * (`MeasuredFeature`), which would find it still off the page. */
  def onPage: Boolean = WebFeatures.connected(el)

  // Under `display: none` a node has no box and reads 0 by 0: a button made in a hidden panel was an empty pill once
  // the panel showed, since nothing measures it again then. What hides it is laid out, undrawn, for the read instead.
  private def box(): dom.DOMRect = {
    everyui.perf.PerfCounters.read()
    val r = el.getBoundingClientRect()
    if (r.width == 0.0 && r.height == 0.0 && RenderNode.reveal(el)) el.getBoundingClientRect() else r
  }

  // The box on the screen is the laid-out one turned and scaled by every transform on the way up (a row of words in a
  // container scaled by 1.25 measured 1.25 wide, and was spread apart by as much again as the layout placed it), which
  // the whole-pixel layout size (offsetWidth) is not: a box more than a pixel from it is under a transform, past the
  // root's own (the size the app is drawn at, which the box is read over).
  // Only looked at where the node, or one holding it, is turned or scaled (`RenderNode.turned`, marked
  // `data-everyui-turned`): elsewhere its box is under no transform but the root's, and the second read (offsetWidth,
  // which makes the browser lay the page out) is spared.
  private def transformed(r: dom.DOMRect): Boolean =
    RenderNode.turned > 0 && WebFeatures.closest(el, "[data-everyui-turned]") != null && {
      val at = RenderNode.drawnAt
      math.abs(r.width / at - el.offsetWidth) > 1.0 || math.abs(r.height / at - el.offsetHeight) > 1.0
    }

  // whether it is turned or scaled now, by its own transform (`setRotation`, `setScale`) or its motion's, each counted
  // once in `RenderNode.turned`
  private var turnedStill = false
  private var turnedMoving = false
  private def turning(still: Boolean, moving: Boolean): Unit = {
    val was = turnedStill || turnedMoving
    turnedStill = still
    turnedMoving = moving
    val now = still || moving
    if (now != was) {
      RenderNode.turned += (if (now) 1 else -1)
      if (now) el.setAttribute("data-everyui-turned", "") else el.removeAttribute("data-everyui-turned")
    }
  }

  // The size as laid out, to the fraction of a pixel (what cutting words to fit measures by), untouched by any
  // transform: the used width or height, with the padding and edge a content box leaves out of it.
  private def laidOut(horizontal: Boolean): Double = {
    val s = dom.window.getComputedStyle(el)
    def px(v: String): Double = if (v == null || !v.endsWith("px")) 0.0 else v.dropRight(2).toDoubleOption.getOrElse(0.0)
    val size = px(if (horizontal) s.width else s.height)
    if (size <= 0.0) (if (horizontal) el.offsetWidth else el.offsetHeight)
    else if (s.boxSizing == "border-box") size
    else if (horizontal) size + px(s.paddingLeft) + px(s.paddingRight) + px(s.borderLeftWidth) + px(s.borderRightWidth)
    else size + px(s.paddingTop) + px(s.paddingBottom) + px(s.borderTopWidth) + px(s.borderBottomWidth)
  }

  // the first of the elements a node keeps after its children (a form's submit button), which children go before
  private[render] var tail: dom.Element = null
  def append(child: RenderNode): Unit = {
    place(child.el, tail)
    if (child.moving != null) child.moving.place()
    if (child.rotation != 0.0) cutAround(el)
  }
  def insert(child: RenderNode, index: Int): Unit = {
    val before = Option(RenderNode.childAt(el, index)).getOrElse(tail)
    if (before eq child.el) () else {
      place(child.el, before)
      if (child.moving != null) child.moving.place()
    }
    if (child.rotation != 0.0) cutAround(el)
  }
  // A node already on the page is moved where the browser has a move that keeps it as it is (`moveBefore`): a field
  // moved by insertBefore loses the focus, and with it the menu a password manager had open under it.
  private def place(child: dom.Element, before: dom.Element): Unit = {
    val move = el.asInstanceOf[js.Dynamic].moveBefore
    val moved = !js.isUndefined(move) && WebFeatures.connected(child) && WebFeatures.connected(el) &&
      (try {
        el.asInstanceOf[js.Dynamic].moveBefore(child, before)
        true
      } catch {
        case _: Throwable => false
      })
    if (!moved) el.insertBefore(child, before)
    // a video moved with its source, itself or in a box moved, looked at where an engine lets the source go (MoveReset)
    WebMedia.placed(child)
    WebHover.changed(child)
  }

  /** Detach from the parent, if attached. */
  def remove(): Unit = if (el.parentNode != null) {
    el.parentNode.removeChild(el)
    WebHover.changed(el)
    if (moving != null) moving.place()
  }

  /** Done with for good (`Component.dispose`): nothing to let go here, an element no longer held being the collector's. */
  def dispose(): Unit = ()

  // whether it is an `img` (`Nodes.image`)
  private def isImage: Boolean = el.tagName == "IMG"
  def setWidth(width: Double): Unit = {
    counted("width", width.toString)
    el.style.width = width.toString + "px"
    // a picture's size stated on the `img` too, as the browser's lazy loading and its layout like it before it comes
    if (isImage) el.setAttribute("width", math.round(width).toString)
    WebHover.changed(el)
  }
  def setHeight(height: Double): Unit = {
    counted("height", height.toString)
    el.style.height = height.toString + "px"
    if (isImage) el.setAttribute("height", math.round(height).toString)
    WebHover.changed(el)
  }

  /** `"#rrggbb"`, or `""` for transparent. */
  def setBackgroundColor(hex: String): Unit = {
    counted("background", hex)
    styled("background-color", if (hex.isEmpty) "transparent" else WebFeatures.colour(hex))
  }

  def setRadius(radius: Double): Unit = {
    counted("radius", radius.toString)
    styled("border-radius", radius.toString + "px")
  }

  /** An edge `width` pixels wide, inside the box (an inset shadow follows the corners and changes no size). */
  def setBorder(width: Double, hex: String): Unit = {
    edge = if (hex.isEmpty || width <= 0.0) "" else "inset 0 0 0 " + width.toString + "px " + WebFeatures.colour(hex)
    paintShadows()
  }

  /** A linear gradient over the box (`everyui.Gradient`'s encoding), or none for `""`. */
  /** A radial gradient, its centre `x`, `y` and its radius in pixels (the box `width` by `height`), its stops from the
    * centre out. */
  def setRadialGradient(x: Double, y: Double, radius: Double, width: Double, height: Double, stops: String): Unit =
    el.style.backgroundImage = if (stops.isEmpty) "none" else RenderNode.radialGradient(x, y, radius, stops)
  /** How much of it shows, by a gradient's alpha (CSS `mask-image`): linear at `angle` where `radius` is negative, else
    * radial about `x`, `y`; none for `""`. */
  def setMask(angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = {
    val image = if (stops.isEmpty) "" else if (radius < 0.0) RenderNode.linearGradient(angle, stops)
      else RenderNode.radialGradient(x, y, radius, stops)
    if (image.isEmpty) {
      el.style.removeProperty("mask-image")
      el.style.removeProperty("-webkit-mask-image")
    } else {
      el.style.setProperty("mask-image", image)
      el.style.setProperty("-webkit-mask-image", image)
    }
  }
  /** Every shadow layer, each with its spread (`Shadow.encode`), in place of the one `setShadow` drew. */
  def setShadowLayers(layers: String): Unit = {
    drop = everyui.Shadow.decode(layers).map { case (x, y, blur, spread, hex) =>
      x.toString + "px " + y.toString + "px " + blur.toString + "px " + spread.toString + "px " + WebFeatures.colour(hex)
    }.mkString(", ")
    paintShadows()
  }
  /** What shows through it blurred (CSS `backdrop-filter`), its own content sharp; 0 for none. */
  def setBackdropBlur(radius: Double): Unit = {
    val value = if (radius <= 0.0) "" else "blur(" + radius.toString + "px)"
    el.style.setProperty("backdrop-filter", value)
    el.style.setProperty("-webkit-backdrop-filter", value)
  }

  def setGradient(angle: Double, stops: String): Unit =
    el.style.backgroundImage = if (stops.isEmpty) "none" else RenderNode.linearGradient(angle, stops)

  /** The letters painted with a gradient: the box's background, clipped to the text. */
  def setTextGradient(angle: Double, stops: String): Unit = {
    textFilled = stops.nonEmpty
    el.style.backgroundImage = if (textFilled) RenderNode.linearGradient(angle, stops) else "none"
    el.style.setProperty("-webkit-background-clip", if (textFilled) "text" else "border-box")
    el.style.setProperty("background-clip", if (textFilled) "text" else "border-box")
    styled("color", if (textFilled) "transparent" else textColor)
  }

  /** A layer of its own for the compositor, where the engine draws what is over one rightly (WebFeatures.ownLayers). */
  def setCached(cached: Boolean): Unit =
    if (WebFeatures.ownLayers) el.style.setProperty("will-change", if (cached) "transform" else "auto")

  private var animations: List[js.Dynamic] = Nil

  /** What the motion is for, told when it is set (a Roku logs it for everyui_debug_motion); nothing here. */
  def setMotionOwner(owner: () => String): Unit = ()
  /** Each track an animation of one of the element's own transform properties (`translate`, `rotate`, `scale`), which
    * the browser applies before `transform` and runs off the page's thread, or of its opacity, paused while the
    * element is hidden (`setVisible`) or out of the browser's view (an IntersectionObserver's word): Chrome runs an
    * animation of an element hidden by its own `display: none`, or one it does not paint as it is out of the view, on
    * the page's thread, a style recalculation each frame for as long as it lasts (a transcript's spinner for older
    * messages, hidden until they load, did so for the transcript's life, and the spinners of running tool calls
    * scrolled below the window, each frame), where one hidden by a box it is in costs nothing. A motion that moves the
    * element itself is paused by whether the box it is in is in the view, not the element: one that takes it out of
    * the view to bring it back elsewhere goes on. As the desktop's and Android's Motion stop theirs. */
  def setMotion(tracks: List[everyui.motion.Track]): Unit = {
    import everyui.motion.Track
    turning(turnedStill, tracks.exists(t => t.property == Track.Rotation || t.property == Track.Scale))
    animations.foreach(_.cancel())
    // watched afresh, as what to watch may change with the motion
    movesItself = tracks.exists(_.property != Track.Opacity)
    if (viewWatch != null) {
      viewWatch.disconnect()
      viewWatch = null
      watchedNow = null
      inView = true
    }
    // where the page has no `translate`, `rotate` and `scale` of their own (Chromium 104), a track of one moves the
    // `transform`, before the node's own: one such track at a time, the last
    val own = Option.when(!WebFeatures.transformProperties)(el.style.transform)
    animations = tracks.map { track =>
      val frames = track.keys.map { k =>
        val frame = js.Dynamic.literal(offset = k.at)
        def moved(property: String, value: String, function: String): Unit =
          own.fold(frame.updateDynamic(property)(value))(t => frame.updateDynamic("transform")((function + " " + t).trim))
        track.property match {
          case Track.Position => moved("translate", k.a.toString + "px " + k.b.toString + "px",
            "translate(" + k.a.toString + "px, " + k.b.toString + "px)")
          case Track.Rotation => moved("rotate", k.a.toString + "rad", "rotate(" + k.a.toString + "rad)")
          case Track.Opacity => frame.updateDynamic("opacity")(k.a)
          case _ => moved("scale", k.a.toString + " " + k.b.toString, "scale(" + k.a.toString + ", " + k.b.toString + ")")
        }
        frame
      }
      val timing = js.Dynamic.literal(duration = track.seconds * 1000.0, delay = track.delay * 1000.0,
        iterations = Double.PositiveInfinity, easing = "linear")
      el.asInstanceOf[js.Dynamic].animate(js.Array(frames*), timing)
    }
    pace()
  }
  // whether it is in the browser's view, as the observer watching it while it is shown with a motion last said
  private var inView = true
  private var viewWatch: js.Dynamic = null
  // what the observer watches (`watched`), and whether the motion moves the element itself (a place, a turn, a scale)
  private var watchedNow: js.Dynamic = null
  private var movesItself = false

  // the element, or, where its motion moves it, the box it is in, which its motion does not move: an element watched
  // itself was paused as its own motion took it out of the view (a leaf falling past the edge, to come in again at the
  // other) and stood there, out of it, for good; an element not yet in a box is watched itself until it is
  private def watched: js.Dynamic = {
    val box = el.parentNode.asInstanceOf[js.Dynamic]
    if (movesItself && box != null && box.nodeType.asInstanceOf[Int] == 1) box else el.asInstanceOf[js.Dynamic]
  }

  // its animations run while it is shown and in the browser's view, and are paused otherwise; only what is running is
  // paused, and only what was paused goes on: a finished one played again would start over
  private def pace(): Unit = {
    val watching = animations.nonEmpty && !hiddenNow
    if (watching && viewWatch == null && WebFeatures.has("IntersectionObserver")) {
      val heard: js.Function1[js.Array[js.Dynamic], Unit] = entries => {
        val target = watched
        if (!(target eq watchedNow)) {
          // put in a box since it was first watched: the box watched instead, which says next
          viewWatch.unobserve(watchedNow)
          watchedNow = target
          viewWatch.observe(target)
        }
        else entries.filter(_.target eq watchedNow).lastOption.foreach { e =>
          // (`isIntersecting` from Chromium 58; before it, any of it in view)
          inView = if (js.isUndefined(e.isIntersecting)) e.intersectionRatio.asInstanceOf[Double] > 0.0
            else e.isIntersecting.asInstanceOf[Boolean]
          pace()
        }
      }
      viewWatch = js.Dynamic.newInstance(js.Dynamic.global.IntersectionObserver)(heard)
      watchedNow = watched
      viewWatch.observe(watchedNow)
    }
    else if (!watching && viewWatch != null) {
      viewWatch.disconnect()
      viewWatch = null
      watchedNow = null
      inView = true
    }
    val run = !hiddenNow && inView
    animations.foreach { a =>
      // (Chromium 38's player has no `playState` and no `pause`: its motions run on)
      val state = if (js.typeOf(a.playState) == "string") a.playState.asInstanceOf[String] else ""
      if (run) { if (state == "paused") a.play() } else if (state == "running") a.pause()
    }
  }

  /** A soft shadow under the box, or none for `""`. */
  def setBlur(radius: Double): Unit = {
    blurPx = radius
    filtered()
  }
  /** Drawn `share` darker (0 as it is): a picture's stand-in for its blur where blur is not drawn
    * (`everyui.perf.Quality`), one pass of the colours rather than a blur's many. */
  def setDarken(share: Double): Unit = {
    darkened = share
    filtered()
  }
  private var blurPx = 0.0
  private var darkened = 0.0
  // the blur and the darkening in the one filter, by the name the engine knows it (`-webkit-filter` before Chromium 53)
  private def filtered(): Unit = {
    val blur = if (blurPx <= 0.0) "" else "blur(" + blurPx.toString + "px)"
    val dark = if (darkened <= 0.0) "" else "brightness(" + math.max(0.0, 1.0 - darkened).toString + ")"
    el.style.setProperty(WebFeatures.filter, if (blur.isEmpty) dark else if (dark.isEmpty) blur else blur + " " + dark)
  }
  def setShadow(x: Double, y: Double, blur: Double, hex: String): Unit = {
    drop = if (hex.isEmpty) "" else x.toString + "px " + y.toString + "px " + blur.toString + "px " + WebFeatures.colour(hex)
    paintShadows()
  }

  /** The edge and the drop shadow are both box shadows, so each keeps the other. */
  private def paintShadows(): Unit = {
    val all = List(edge, drop).filter(_.nonEmpty)
    el.style.setProperty("box-shadow", if (all.isEmpty) "none" else all.mkString(", "))
  }

  /** The distance between lines of wrapped text, in pixels. */
  def setLineHeight(px: Double): Unit = el.style.lineHeight = px.toString + "px"

  /** Extra space after each letter, in pixels (0 for the face's own); the box, and so the measured width, takes it. */
  /** A variable face's optical sizing ("auto", "none", or "" for the page's) and axes (`font-variation-settings`,
    * "" for none), set on the node itself: a field's own font shorthand (the browser's for an input) would otherwise
    * put them back to auto, and words are measured by their box, so they measure as they are drawn. */
  def setFontAxes(opticalSizing: String, variations: String): Unit = {
    guessOff = opticalSizing == "auto" || variations.nonEmpty
    if (opticalSizing.isEmpty) el.style.removeProperty("font-optical-sizing")
    else el.style.setProperty("font-optical-sizing", opticalSizing)
    if (variations.isEmpty) el.style.removeProperty("font-variation-settings")
    else el.style.setProperty("font-variation-settings", variations)
  }
  def setLetterSpacing(px: Double): Unit = {
    guessSpacing = px
    el.style.letterSpacing = if (px == 0.0) "" else px.toString + "px"
  }

  /** Slanted or upright: CSS font-style, drawn in the family's italic face where one is registered and slanted by the
    * browser where not; the box, and so the measured width, takes it. */
  def setItalic(on: Boolean): Unit = {
    guessItalic = on
    el.style.fontStyle = if (on) "italic" else ""
  }

  /** Where a link goes (the node is an `<a>`, `Nodes.link`), in a new tab with `newTab`. */
  def setHref(href: String, newTab: Boolean): Unit = {
    if (everyui.component.NavigationUrl.safe(href)) el.setAttribute("href", href)
    else el.removeAttribute("href")
    if (newTab) {
      el.setAttribute("target", "_blank")
      el.setAttribute("rel", "noopener")
    }
    else {
      el.removeAttribute("target")
      el.removeAttribute("rel")
    }
  }

  /** The text as styled runs: spans, `<a>`s for links, and the words alone for a run in the paragraph's own style. A
    * click on a link is `follow`ed (a path on this site shown in place, any other opened, unless the app says
    * otherwise); one clicked with a modifier is the browser's (a new tab). Runs that begin as the last did keep what
    * draws them, only those from the first that changed made again: code that grows as an answer streams in writes its
    * last lines, not the whole block. A run drawn as the one in its place in every way but its words keeps its node
    * too, its words written into it (`RenderNode.reworded`), so a line whose time moves on each second makes nothing of
    * the page's. One in a highlighted passage whose wash alone changed (its tone) keeps its node and the words in it, only
    * its class another (`RenderNode.rewashed`), and so does every run after it: the page's selection, which is held by
    * the nodes it starts and ends in, stays. A run's colour, lines and wash are a class of the page's (`RenderNode.runClass`), one for each look,
    * rather than a style on each span; its face, weight, slant, size and spacing stay on the span, where the faces its
    * words wait for are found (`TextFit`). */
  def setRuns(runs: List[everyui.text.TextRun], follow: String => Unit): Unit = {
    // (its nodes are the runs drawn, one each, unless something else wrote it since)
    var kept = 0
    if (el.childNodes.length == drawnRuns.size) {
      var was = drawnRuns
      var now = runs
      while (was.nonEmpty && now.nonEmpty && (was.head == now.head || RenderNode.rewordable(was.head, now.head) &&
        RenderNode.reworded(el.childNodes(kept), now.head.text) ||
        RenderNode.rewashed(el.childNodes(kept), was.head, now.head))) {
        kept += 1
        was = was.tail
        now = now.tail
      }
    }
    if (kept == 0) el.textContent = ""
    else while (el.childNodes.length > kept) el.removeChild(el.lastChild)
    // (words in the paragraph's own style, code between its tokens, are words alone, with no span of their own)
    runs.drop(kept).foreach(run => el.appendChild(
      if (run == everyui.text.TextRun(run.text)) dom.document.createTextNode(run.text) else runSpan(run, follow)))
    drawnRuns = runs
  }
  // the runs its nodes draw (`setRuns`)
  private var drawnRuns: List[everyui.text.TextRun] = Nil
  /** Whether the pictures among its runs' words move: the browser plays them, and is told nothing. */
  def setRunsPlaying(on: Boolean): Unit = ()

  /** The run drawn under `x`, `y` in its own box, in the app's units (`setRuns`), where there is one: found among the
    * boxes the page lays each run's words out in, one for each line it takes, so a link wrapped over two lines is
    * found on either and nothing is found between two lines or beside the words. */
  def runAt(x: Double, y: Double): Option[everyui.text.TextRun] =
    if (drawnRuns.isEmpty || el.childNodes.length != drawnRuns.size) None
    else {
      val box = el.getBoundingClientRect()
      // (the page's pixels for each of the app's: a zoom or a transform on the way to it)
      val scale = if (el.offsetWidth > 0.0) box.width / el.offsetWidth else 1.0
      val cx = box.left + x * scale
      val cy = box.top + y * scale
      val range = dom.document.createRange()
      var found: Option[everyui.text.TextRun] = None
      var rest = drawnRuns
      var i = 0
      while (found.isEmpty && rest.nonEmpty) {
        range.selectNodeContents(el.childNodes(i))
        val rects = range.getClientRects()
        var k = 0
        while (found.isEmpty && k < rects.length) {
          val r = rects(k)
          if (cx >= r.left && cx < r.right && cy >= r.top && cy < r.bottom) found = Some(rest.head)
          k += 1
        }
        rest = rest.tail
        i += 1
      }
      found
    }

  /** Where the words from character `from` up to `to` of its runs' words are drawn, in its own box, in the app's units:
    * the boxes the page lays them out in, one for each line and stretch of one direction, a run's picture whole. */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] =
    if (to <= from || drawnRuns.isEmpty || el.childNodes.length != drawnRuns.size) Vector.empty
    else {
      val box = el.getBoundingClientRect()
      // (as `runAt`: the page's pixels for each of the app's; a width of part of a pixel is no zoom)
      val scale = if (el.offsetWidth <= 0.0 || math.abs(box.width - el.offsetWidth) < 1.0) 1.0 else box.width / el.offsetWidth
      val range = dom.document.createRange()
      var out = Vector.empty[everyui.spatial.Rect]
      var rest = drawnRuns
      var i = 0
      var at = 0
      while (rest.nonEmpty && at < to) {
        val end = at + rest.head.text.length
        if (end > from) {
          val node = el.childNodes(i)
          val text = if (node.nodeType == dom.Node.TEXT_NODE) node
            else if (rest.head.image.isEmpty && node.firstChild != null && node.firstChild.nodeType == dom.Node.TEXT_NODE)
              node.firstChild
            else null
          if (text == null) range.selectNodeContents(node)
          else {
            val length = text.nodeValue.length
            range.setStart(text, math.min(length, math.max(0, from - at)))
            range.setEnd(text, math.min(length, math.min(to, end) - at))
          }
          val rects = range.getClientRects()
          var k = 0
          while (k < rects.length) {
            val r = rects(k)
            if (r.width > 0.0 && r.height > 0.0) out = out :+ everyui.spatial.Rect((r.left - box.left) / scale,
              (r.top - box.top) / scale, r.width / scale, r.height / scale)
            k += 1
          }
        }
        at = end
        rest = rest.tail
        i += 1
      }
      out
    }

  // a run drawn: a span, or an `<a>` for a link
  private def runSpan(run: everyui.text.TextRun, follow: String => Unit): html.Element = {
    val span = dom.document.createElement(if (run.href.nonEmpty) "a" else "span").asInstanceOf[html.Element]
    if (run.image.isEmpty) span.textContent = run.text
    else {
      // a picture in place of the words, a square as tall as the letters, so the lines are the same before it loads;
      // its words are what is read out, shown on a hover and copied (RichCopy)
      val img = dom.document.createElement("img").asInstanceOf[html.Image]
      img.src = run.image
      img.alt = run.text
      img.title = if (run.title.nonEmpty) run.title else run.text
      img.setAttribute("draggable", "false")
      img.className = "everyui-run-picture"
      img.style.width = everyui.text.TextRun.pictureEm.toString + "em"
      img.style.height = everyui.text.TextRun.pictureEm.toString + "em"
      img.style.setProperty("object-fit", "contain")
      img.style.verticalAlign = "-0.3em"
      span.appendChild(img)
    }
    // what it is when it is copied (RichCopy): bold, slanted, struck, code
    val marks = (if (run.weight >= 600) "b" else "") + (if (run.italic) "i" else "") + (if (run.strike) "s" else "") +
      (if (run.family.toLowerCase.contains("mono")) "c" else "")
    if (marks.nonEmpty) span.setAttribute("data-run", marks)
    if (run.family.nonEmpty) span.style.fontFamily = RenderNode.families(run.family)
    if (run.weight > 0) span.style.fontWeight = run.weight.toString
    if (run.italic) span.style.fontStyle = "italic"
    if (run.size > 0.0) span.style.fontSize = run.size.toString + "px"
    run.letterSpacing.foreach(px => span.style.letterSpacing = px.toString + "px")
    val look = RenderNode.runClass(run.color, run.underline, run.strike, run.background, run.mark, run.markLine)
    if (look.isEmpty) {
      if (run.color.nonEmpty) span.style.color = WebFeatures.colour(run.color)
      if (run.strike || run.underline)
        span.style.textDecoration = List(Option.when(run.underline)("underline"), Option.when(run.strike)("line-through"))
          .flatten.mkString(" ")
      if (run.mark.nonEmpty) {
        span.style.backgroundColor = WebFeatures.colour(run.mark)
        if (run.markLine.nonEmpty) span.style.boxShadow = "inset 0 -2px 0 " + WebFeatures.colour(run.markLine)
      }
      else if (run.background.nonEmpty) {
        span.style.backgroundColor = WebFeatures.colour(run.background)
        span.style.padding = "0.08em 0.35em"
        span.style.borderRadius = "5px"
      }
    }
    // what it says on a hover (a link's by `Link.describe`), and to a screen reader as its description, after its
    // words, which stay its name
    if (run.title.nonEmpty) {
      span.title = run.title
      span.setAttribute("aria-description", run.title)
    }
    if (run.href.nonEmpty && everyui.component.NavigationUrl.safe(run.href)) {
      span.setAttribute("href", run.href)
      span.className = if (look.isEmpty) "everyui-link" else "everyui-link " + look
      val inApp = run.href.startsWith("/") && !run.href.startsWith("//")
      if (!inApp) {
        span.setAttribute("target", "_blank")
        span.setAttribute("rel", "noopener")
      }
      span.addEventListener("click", (e: dom.MouseEvent) => {
        e.stopPropagation()
        // in an app on a TV (`AppHost`), always followed by the app: the page never goes, nor opens a window
        if (!RenderNode.modified(e) || AppHosts.current.nonEmpty) {
          e.preventDefault()
          follow(run.href)
        }
      })
      // its right click is the browser's, whatever menu the app has around it (open in a new tab, copy the address),
      // unless the app puts up its own over links (`Link.appMenu`); with Shift held, the browser's all the same
      span.addEventListener("contextmenu", (e: dom.MouseEvent) =>
        if (e.shiftKey || !everyui.component.Link.appMenu.get) e.stopPropagation())
    }
    else {
      if (look.nonEmpty) span.className = look
      // the app's to answer (a mention, a link of a scheme of its own: `Link.handle`): pressed as a link is, but no
      // address, to open or to copy; one the app does not answer either goes nowhere, as on every platform
      if (run.href.nonEmpty) {
        span.setAttribute("role", "link")
        span.style.cursor = "pointer"
        span.addEventListener("click", (e: dom.MouseEvent) => {
          e.stopPropagation()
          e.preventDefault()
          follow(run.href)
        })
      }
    }
    span
  }

  /** CSS `position`; `""` is static. */
  /** Whether the mouse is over it, told again as what is under a still mouse moves (WebHover): `over`'s, beside its
    * enter and leave. */
  def onOver(told: Boolean => Unit): Unit = WebHover.watch(el, told)
  /** Whether what hears `kind` here only watches it (a tip's hold): Android's alone, where the view a touch starts on
    * has all of it; here a press reaches what holds this as well. */
  def watchesOnly(kind: PointerKind, only: Boolean): Unit = ()
  /** A pointer event of `kind` ("down", "up", "move", "enter", "leave", "click", or "wheel" with its deltas) with its
    * place in the app's units: the viewport's over the size the app is drawn at. */
  def onPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit = {
    // whether each event came of the pointer moving, looked at before anything hears it (`Pointer.moved`)
    WebPointerMoves.watch()
    listenPointer(kind, f)
  }
  private def listenPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit =
    if (kind == PointerKind.Wheel) el.addEventListener("wheel", (e: dom.WheelEvent) => {
      Platform.pointed(e)
      WheelDelta(e, el, f)
      // a turn something here took (consumed) is its alone, as on every platform: the page, and whatever else the
      // browser would scroll by it, stays where it is (unless the browser is scrolling by the same gesture already)
      if (e.cancelable && everyui.event.Pointer.wheelTaken) e.preventDefault()
    })
    // the app's context menu in place of the browser's, where it put one up (Pointer.menuAnswered): elsewhere, and
    // with Shift held, the browser's own (Copy, Look Up, Inspect)
    else if (kind == PointerKind.Menu) el.addEventListener("contextmenu", (e: dom.MouseEvent) => if (!e.shiftKey) {
      Platform.pointed(e)
      f(e.clientX / RenderNode.heardAt(e), e.clientY / RenderNode.heardAt(e))
      if (everyui.event.Pointer.menuAnswered) e.preventDefault()
    })
    else {
      // (the mouse's, where the browser has no pointer events)
      val name = if (kind == PointerKind.Click) "click" else WebFeatures.pointer(kind.toString.toLowerCase).get
      // a click made of a press on one thing and a release on another is not one (PressOwner)
      if (kind == PointerKind.Click) PressOwner.mark(el)
      el.addEventListener(name, (e: dom.MouseEvent) => {
        if (kind != PointerKind.Click || !PressOwner.splits(e)) {
          Platform.pointed(e)
          // the middle button is the app's (a tab closed), not the browser's scrolling
          if (kind == PointerKind.Down && e.button == 1) e.preventDefault()
          f(e.clientX / RenderNode.heardAt(e), e.clientY / RenderNode.heardAt(e))
        }
      })
      // something that answers a click is clickable: the hand (unless it has a shape of its own, a split's handle's),
      // and no text selection under it
      if (kind == PointerKind.Click) {
        if (el.style.cursor.isEmpty) el.style.cursor = "pointer"
        clickable = true
        if (!selectable) el.style.setProperty(WebFeatures.userSelect, "none")
      }
    }
  private var clickable = false
  private var selectable = false
  private var hearsWords = false

  /** Its words, and those under it, selected by a drag and copied as the browser does (CSS user-select), under the
    * I-beam; what answers a click in it keeps its own "none". A press on the words is told to `Pointer.pressedText`,
    * so that a drag of the app's (a list's row) does not start there. */
  def setSelectable(on: Boolean): Unit = {
    selectable = on
    val value = if (on) "text" else if (clickable) "none" else ""
    el.style.setProperty(WebFeatures.userSelect, value)
    if (on && el.style.cursor.isEmpty) el.style.cursor = "auto"
    if (on && !hearsWords) {
      hearsWords = true
      WebFeatures.pointer("down").foreach(el.addEventListener(_, (e: dom.MouseEvent) =>
        if (selectable && onWords(e.target)) everyui.event.Pointer.pressedText()))
    }
  }

  // whether `target` is in this with nothing that answers a click between: a link in the words answers one (a press on
  // it is a click, not a selection begun, so a list does not put its rows in reading order under it, which moved the
  // row in the page between the press and the release, and the browser then had no click to give)
  private def onWords(target: dom.EventTarget): Boolean = {
    var at = target.asInstanceOf[dom.Node]
    while (at != null && at != el && !(at.isInstanceOf[html.Element] && {
      val e = at.asInstanceOf[html.Element]
      e.style.getPropertyValue(WebFeatures.userSelect) == "none" || e.classList.contains("everyui-link") ||
        e.getAttribute("role") == "link"
    })) at = at.parentNode
    at == el
  }

  /** Every word in it selected, as the browser's Select All selects a page's. */
  def selectText(): Unit = dom.window.getSelection().selectAllChildren(el)

  /** Whether words are selected and the selection reaches into it. */
  def holdsSelection(): Boolean = {
    val s = dom.window.getSelection()
    s != null && !s.isCollapsed && s.rangeCount > 0 &&
      s.getRangeAt(0).asInstanceOf[js.Dynamic].intersectsNode(el).asInstanceOf[Boolean]
  }

  /** What it is when selected words are copied (`Component.copyAs`): its `data-copy`, which `RichCopy` reads off the
    * page as a copy is made. */
  def setCopyAs(tag: String): Unit = {
    if (tag.isEmpty) el.removeAttribute("data-copy") else el.setAttribute("data-copy", tag)
    if (tag.nonEmpty) RichCopy.listen()
  }

  /** The node scrolls its own overflow: the browser's scrollbar, wheel, touch and keys. */
  def setScrollable(vertical: Boolean, horizontal: Boolean): Unit = {
    el.style.overflowY = if (vertical) "auto" else "hidden"
    el.style.overflowX = if (horizontal) "auto" else "hidden"
    el.style.setProperty("scrollbar-width", "thin")
    // a scrollbar on the left, in a right-to-left page, kept off the layout
    if (vertical && !el.classList.contains("everyui-scroll")) ScrollGutter.watch(el)
  }
  /** The scrollbar's thumb colour, on a clear track. */
  def setScrollbarColor(hex: String): Unit = el.style.setProperty("scrollbar-color", if (hex.isEmpty) "auto" else hex + " transparent")
  /** Its scrollbar drawn or not: off, none, and no room kept for one (`scrollbar-width: none`, and for Chrome and
    * Safari a rule for the class, as a scrollbar's own pseudo-element cannot be styled on the element), the gutter
    * measured again so what it holds is placed as having none. It scrolls as before. */
  def setScrollbarShown(shown: Boolean): Unit = {
    RenderNode.barless()
    if (shown) el.classList.remove("everyui-nobar") else el.classList.add("everyui-nobar")
    el.style.setProperty("scrollbar-width", if (shown) "thin" else "none")
    ScrollGutter.measure(el)
  }
  /** A wheel turned down over it scrolls it sideways (`ScrollContainer.wheelAlong`), as far as it goes, and only that
    * far is kept from the page; a sideways turn, or one with Shift (the browser's own way) or Ctrl (a zoom), is left
    * to the browser. */
  def setWheelAlong(on: Boolean): Unit = {
    wheelAlong = on
    if (on && !wheelAlongHeard) {
      wheelAlongHeard = true
      el.addEventListener("wheel", (e: dom.WheelEvent) =>
        if (wheelAlong && !e.shiftKey && !e.ctrlKey && e.deltaX == 0.0 && e.deltaY != 0.0) WheelDelta(e, el, (_, down) => {
          val at = scrolled(true)
          val to = math.max(0.0, math.min(el.scrollWidth - el.clientWidth, at + down))
          if (math.abs(to - at) >= 0.5) {
            setScrollLeft(to)
            e.preventDefault()
          }
        }), WebFeatures.listening(capture = false, passive = false))
    }
  }
  private var wheelAlong = false
  private var wheelAlongHeard = false
  /** Its ends faded to clear over `start` and `end` pixels (its left and right, or its top and bottom), showing what is
    * behind: a mask on the node, which stays where the node is as what it holds scrolls under it. */
  def setEdgeFade(horizontal: Boolean, start: Double, end: Double): Unit = {
    val mask = if (start <= 0.0 && end <= 0.0) ""
      else "linear-gradient(to " + (if (horizontal) "right" else "bottom") + ", transparent 0px, black " +
        start.toString + "px, black calc(100% - " + end.toString + "px), transparent 100%)"
    el.style.setProperty("mask-image", mask)
    el.style.setProperty("-webkit-mask-image", mask)
  }
  def setScrollTop(y: Double): Unit = el.scrollTop = y
  /** Scrolled `x` sideways from its start edge, which is the right in a right-to-left page. */
  def setScrollLeft(x: Double): Unit = el.scrollLeft = fromStart(x)
  /** Hear the node scroll its own overflow (a wheel, a finger, the scrollbar, or a scroll the app asked for): a
    * ScrollContainer keeps its offset with it. */
  def onScrolled(f: () => Unit): Unit = el.addEventListener("scroll", (_: dom.Event) => f())
  /** A scroll that runs from its left in every language (a timeline): the browser counts it left to right, while what
    * it holds still reads the page's way. */
  def setLeftToRight(): Unit = {
    leftToRight = true
    el.classList.add("everyui-ltr")
  }
  private var leftToRight = false
  /** How far the node has scrolled its own overflow, from its start edge. */
  def scrolled(horizontal: Boolean): Double = if (horizontal) fromStart(el.scrollLeft) else el.scrollTop
  /** Scroll its overflow to `to` as the browser glides a smooth scroll, which a newer one takes over mid-way; at once
    * where an element has no `scrollTo` (Chromium 61). */
  def scrollSmoothly(to: Double, horizontal: Boolean): Unit =
    if (js.typeOf(el.asInstanceOf[js.Dynamic].scrollTo) != "function") {
      if (horizontal) setScrollLeft(to) else setScrollTop(to)
    }
    else {
      val options = js.Dynamic.literal(behavior = "smooth")
      if (horizontal) options.left = fromStart(to) else options.top = to
      el.asInstanceOf[js.Dynamic].scrollTo(options)
    }
  // a sideways scroll from its start edge as the browser counts it, and back again: in a right-to-left page the start
  // is the right, which a browser counts down from 0 (as the spec has it), up from 0 (the old Edge), or down from the
  // far end (Chrome before 85, as on an older television)
  private def fromStart(x: Double): Double =
    if (leftToRight || dom.document.documentElement.getAttribute("dir") != "rtl") x
    else RenderNode.rtlScroll match {
      case RenderNode.Negative => -x
      case RenderNode.Reverse => x
      case _ => el.scrollWidth - el.clientWidth - x
    }
  /** Whether the platform draws this: what a scroll has out of sight is not drawn at all. */
  def setVisible(visible: Boolean): Unit = {
    counted("display", visible.toString)
    hiddenNow = !visible
    if (visible) unheld()
    if (laidOut) undrawn(!visible) else el.style.display = if (visible) "" else "none"
    pace()
    WebHover.changed(el)
    // no longer laid out only to be measured (RenderNode.reveal)
    if (!laidOut && el.style.visibility.nonEmpty) el.style.visibility = ""
  }
  // whether it is hidden (`setVisible`), and laid out all the same while it is (`setLaidOutHidden`)
  private var hiddenNow = false
  private var laidOut = false
  /** Laid out while it is hidden, or not: hidden, it is `visibility: hidden` rather than `display: none`, so its
    * boxes are kept and a read of its size lays out only what changed in it, and it is cut to its box
    * (`overflow: clip`, where it has no clip of its own), so what it holds adds nothing to the page's scroll. A screen
    * reader passes over what is not visible either way. */
  def setLaidOutHidden(on: Boolean): Unit = if (on != laidOut) {
    laidOut = on
    if (on) unheld()
    if (hiddenNow) {
      if (on) el.style.display = ""
      undrawn(on)
      if (!on) el.style.display = "none"
    }
  }
  // (the clip it was given for it, to be taken away with it)
  private var undrawnClip = false
  private def undrawn(on: Boolean): Unit = {
    el.style.visibility = if (on) "hidden" else ""
    if (on && el.style.overflow.isEmpty) {
      el.style.overflow = WebFeatures.overflowClip
      undrawnClip = true
    }
    else if (!on && undrawnClip) {
      if (el.style.overflow == WebFeatures.overflowClip) el.style.overflow = ""
      undrawnClip = false
    }
    // (hidden on purpose now, not laid out for a read and hidden again before the frame: `RenderNode.reveal`)
    if (on) RenderNode.unreveal(el)
  }
  /** Hidden from the page by the scroll it is in, out of its view, or shown again: `hidden="until-found"`, which the
    * browser lays out and draws no more (`content-visibility: hidden`, the box kept) while its find in page still
    * finds the words in it, telling `found` (`beforematch`) as it shows it and scrolls to it. A browser without it hides
    * it as `hidden` does, and finds nothing in it. */
  def setCulled(culled: Boolean, found: () => Unit): Unit = {
    counted("culled", culled.toString)
    if (culled) {
      if (finding.isEmpty) {
        val heard: js.Function1[dom.Event, Unit] = _ => found()
        el.addEventListener("beforematch", heard)
        finding = Some(heard)
      }
      el.setAttribute("hidden", "until-found")
    }
    else {
      el.removeAttribute("hidden")
      // (heard only while it is hidden)
      finding.foreach(f => el.removeEventListener("beforematch", f))
      finding = None
    }
    WebHover.changed(el)
  }
  private var finding: Option[js.Function1[dom.Event, Unit]] = None
  def setOpacity(opacity: Double): Unit = {
    counted("opacity", opacity.toString)
    styled("opacity", opacity.toString)
  }

  /** Clipping is the browser's overflow; a scrollable node already clips. */
  def setClip(width: Double, height: Double): Unit = if (el.style.overflowY != "auto") {
    el.style.overflow = "hidden"
    // (its own now: neither undone with the box's nor pinned)
    boxClipped = false
    pin(false)
    stack(BoxClip.stacks(WebFeatures.overflowClips))
    if (RenderNode.holdsTurned(el)) cutAround(el)
  }
  /** Cut to its box by its container (`Container.clipsToBox`): `overflow: clip`, which unlike `hidden` makes no scroll
    * box, so nothing in it is scrolled into sight within it as it takes the focus, and its own shadow is drawn whole.
    * Before Chromium 90 `overflow: hidden`, pinned: put back unscrolled whenever the browser shifts it (`BoxClip`), so
    * a poster's corners are cut to a rounded card on an old TV too. A clip of its own (`setClip`, a scroll's) is never
    * undone; one it was given only while hidden (`setLaidOutHidden`) is taken over. */
  def setBoxClip(on: Boolean, width: Double, height: Double): Unit =
    if (on) {
      val unset = el.style.overflow.isEmpty && el.style.overflowX.isEmpty && el.style.overflowY.isEmpty
      if (unset || undrawnClip) {
        el.style.overflow = WebFeatures.overflowClip
        undrawnClip = false
        boxClipped = true
        pin(BoxClip.pinned(WebFeatures.overflowClip))
        stack(BoxClip.stacks(WebFeatures.overflowClips))
      }
    }
    else if (boxClipped) {
      boxClipped = false
      pin(false)
      stack(false)
      // (hidden and laid out still: the clip stays, as that one's)
      if (hiddenNow && laidOut) undrawnClip = true
      else if (el.style.overflow == WebFeatures.overflowClip) el.style.overflow = ""
    }
  // whether it is cut to its box (`setBoxClip`), and what holds it unscrolled where that makes a scroll box: a passive
  // listener on it alone, made only then (none where the engine has `overflow: clip`)
  private var boxClipped = false
  private var pinning: js.Function1[dom.Event, Unit] = null
  private def pin(on: Boolean): Unit =
    if (on && pinning == null) {
      pinning = _ => if (el.style.overflowX == "hidden" && el.style.overflowY == "hidden" &&
        BoxClip.shifted(el.scrollTop, scrolled(horizontal = true))) {
        el.scrollTop = 0.0
        setScrollLeft(0.0)
      }
      el.addEventListener("scroll", pinning, WebFeatures.listening(capture = false, passive = true))
    }
    else if (!on && pinning != null) {
      el.removeEventListener("scroll", pinning, WebFeatures.listening(capture = false, passive = true))
      pinning = null
    }
  // a stacking context of its own (`z-index: 0`, no layer) where it clips with `hidden` on an old engine, which cut
  // nothing positioned in it to its rounded corners without one (Chromium 53: a poster square on its rounded card)
  private var stacked = false
  private def stack(on: Boolean): Unit =
    if (on && !stacked && el.style.zIndex.isEmpty) {
      el.style.zIndex = "0"
      stacked = true
    }
    else if (!on && stacked) {
      if (el.style.zIndex == "0") el.style.zIndex = ""
      stacked = false
    }
  def setTooltip(text: String): Unit = el.title = text
  // the hidden element holding its description, last among its own, where it has one
  private var described: Option[html.Element] = None
  /** What a screen reader hears of it after its name (a list row's tip): `aria-describedby` pointing at a hidden element of
    * its own, kept after its children, which a reader of every browser takes a description from and which goes with it. */
  def setDescription(text: String): Unit = if (text.isEmpty) {
    described.foreach { d =>
      if (tail eq d) tail = null
      el.removeChild(d)
    }
    described = None
    sayDescribedBy()
  } else {
    val d = described.getOrElse {
      val made = dom.document.createElement("div").asInstanceOf[html.Element]
      made.id = RenderNode.describedId()
      made.setAttribute("hidden", "")
      el.appendChild(made)
      if (tail == null) tail = made
      described = Some(made)
      sayDescribedBy()
      made
    }
    // (written into the words there are, where it has some: a description that follows a clock makes no nodes)
    if (!RenderNode.reworded(d, text)) d.textContent = text
  }
  // what shows its description on the screen (`setDescribedBy`), read after its own
  private var describer: Option[RenderNode] = None
  // `aria-describedby`: its own description's element, then the one shown on the screen
  private def sayDescribedBy(): Unit = {
    val ids = described.map(_.id).toList ++ describer.map(RenderNode.idOf).toList
    if (ids.isEmpty) el.removeAttribute("aria-describedby") else el.setAttribute("aria-describedby", ids.mkString(" "))
  }
  /** What shows its description on the screen: `aria-describedby` points at it too, after its own description. */
  def setDescribedBy(by: Option[RenderNode]): Unit = {
    describer = by
    sayDescribedBy()
  }
  /** What shows its name on the screen: `aria-labelledby` points at it. */
  def setLabelledBy(label: Option[RenderNode]): Unit = label match {
    case Some(l) => el.setAttribute("aria-labelledby", RenderNode.idOf(l))
    case None => el.removeAttribute("aria-labelledby")
  }
  /** A drawing's figures (everyui.draw.Drawing): a `<path>` each in its `<svg>`, the elements kept and only their
    * attributes changed, so a row of a long list handed another item does no more than that. */
  def setFigures(figures: List[everyui.draw.Figure]): Unit = {
    val svg = el.firstElementChild
    if (svg != null) {
      while (svg.childElementCount > figures.size) svg.removeChild(svg.lastElementChild)
      while (svg.childElementCount < figures.size) svg.appendChild(dom.document.createElementNS(RenderNode.svgNs, "path"))
      var shape = svg.firstElementChild
      figures.foreach { f =>
        shape.setAttribute("d", f.path.svg)
        shape.setAttribute("fill", f.fill.map(_.toHex).getOrElse("none"))
        shape.setAttribute("fill-opacity", f.fill.map(_.alpha.toString).getOrElse("1"))
        shape.setAttribute("fill-rule", if (f.evenOdd) "evenodd" else "nonzero")
        shape.setAttribute("stroke", f.stroke.map(_.toHex).getOrElse("none"))
        shape.setAttribute("stroke-opacity", f.stroke.map(_.alpha.toString).getOrElse("1"))
        shape.setAttribute("stroke-width", f.width.toString)
        shape = shape.nextElementSibling
      }
    }
  }
  /** A finger dragged on it drags it, rather than scrolling or zooming the page (CSS touch-action). */
  def setTouchDrags(on: Boolean): Unit = el.style.setProperty("touch-action", if (on) "none" else "")
  /** A finger dragged up or down on it is the app's (a list that scrolls itself), while one dragged across, or two
    * pinching, are still the browser's: left to the browser, a vertical drag was taken for the page's own pan a few
    * pixels in, and the app heard no more of it (pointercancel). So too where it begins on a scroll in it
    * (`TouchScrolls`). */
  def setTouchScrolls(on: Boolean): Unit = {
    el.style.setProperty("touch-action", if (on) "pan-x pinch-zoom" else "")
    if (on) TouchScrolls.keep(el)
  }
  /** Drawn past the edges of the screen, to the window's: there is nothing past them here (`Platform.windowBox`). */
  def setPastScreen(on: Boolean): Unit = ()
  /** How far a list that scrolls itself has scrolled, and how far it can, in pixels, for a test or a tool to read off
    * the page where it has no `scrollTop` of its own: `data-everyui-scroll` and `data-everyui-scroll-max`. */
  def setScrolled(at: Double, furthest: Double): Unit = {
    el.setAttribute("data-everyui-scroll", (math.round(at * 10.0) / 10.0).toString)
    el.setAttribute("data-everyui-scroll-max", (math.round(furthest * 10.0) / 10.0).toString)
  }
  /** The pointer's shape over it, by its CSS name ("col-resize", "text"); "" leaves the page's own. */
  def setCursor(name: String): Unit = el.style.cursor = name

  def setPositionType(name: String): Unit = el.style.position = if (name.isEmpty) "static" else name

  def setWhiteSpace(value: String): Unit = el.style.whiteSpace = value
  /** How many columns apart a tab's stops are in its words (`tab-size`). */
  def setTabSize(columns: Int): Unit = el.style.setProperty("tab-size", columns.toString)

  /** The picture the `img` draws, or none: its `src` taken away, so the page holds nothing decoded for it while it is
    * out of sight (`ImageView.showing`), and set again as it comes back, from the page's own store of pictures. */
  def setImageSource(uri: String): Unit = {
    if (images != null) images.ask(uri)
    if (uri.isEmpty) el.removeAttribute("src") else el.setAttribute("src", uri)
    if (moving != null) moving.asked()
    // a tint set before the picture came masks with it now: set first, it had masked with no picture, and drew nothing
    if (tint.nonEmpty) masked()
  }
  /** `f` told whether the picture asked for last is drawn (`setImageSource`), as it comes or fails: (true, false), or
    * (false, whether the one before it still is). `unhearImage` tells nobody any more. */
  def hearImage(f: (Boolean, Boolean) => Unit): Unit = el match {
    case img: html.Image =>
      unhearImage()
      images = new ImageWatch(img, f, () => {
        if (moving != null) moving.asked()
        if (tint.nonEmpty) masked()
      })
    case _ => ()
  }
  def unhearImage(): Unit = if (images != null) {
    images.stop()
    images = null
  }
  /** Whether the picture asked for last is still on its way, and nothing drawn meanwhile. */
  def imageComing(): Boolean = images != null && images.coming
  // what the page says of the pictures it is given, while something listens
  private var images: ImageWatch = null
  /** Whether its picture moves, where it is one that does: the browser plays each it is given and rests those out of
    * sight, so a node untold plays, and only stopping one makes anything (`MovingImage`). */
  def setImagePlaying(on: Boolean): Unit = if (moving != null || !on) mover.foreach(_.play(on))
  /** Whether its picture is smoothed as it is drawn larger than it is, or each of its pixels a square. */
  def setImageSmooth(on: Boolean): Unit =
    if (on) el.style.removeProperty("image-rendering") else el.style.setProperty("image-rendering", "pixelated")
  /** `f` told whether its picture is one that moves, now and as that changes: read from its bytes once it has come. */
  def hearImageMoves(f: Boolean => Unit): Unit = mover.foreach(_.hear(f))
  // what stops its picture, or finds out whether it moves, made as either is first asked
  private var moving: MovingImage = null
  private def mover: Option[MovingImage] = el match {
    case img: html.Image =>
      if (moving == null) {
        moving = new MovingImage(img, () => covered())
        if (tint.nonEmpty) moving.tinted(tint)
      }
      Some(moving)
    case _ => None
  }
  // its picture drawn out of its box while a canvas draws it stopped, or in it again
  private def covered(): Unit =
    if (tint.nonEmpty) masked() else el.style.setProperty("object-position", if (moving.covers) RenderNode.outOfBox else "")

  // ---- a `video` or `audio` element (`Nodes.video`, `Nodes.audio`); on any other node these do nothing ----
  private def media: Option[js.Dynamic] =
    if (el.tagName == "VIDEO" || el.tagName == "AUDIO") Some(el.asInstanceOf[js.Dynamic]) else None
  // the playing itself, the browser's own or hls.js's (WebMedia)
  private lazy val webMedia = new WebMedia(el, Option(videoPath))
  // a video's boxes marked before Chromium 62 (VideoPath, `Nodes.media`), null elsewhere
  private[render] var videoPath: VideoPath = null

  /** Sent with every request an HLS stream makes through hls.js; the browser's own player sends none, so a plain
    * file's token must ride in its address. */
  def setMediaHeaders(headers: Map[String, String]): Unit = if (media.nonEmpty) webMedia.headers = headers

  // of a server held to a key, which a video is refused from here, and of a player that cannot be told
  def setMediaReaches(reaches: Option[String => Boolean]): Unit = ()
  def setMediaRetries(on: Boolean): Unit = ()
  def setMediaSource(url: String): Unit = if (media.nonEmpty) webMedia.source(url)
  /** Where the next source starts, in seconds. */
  def setMediaStart(seconds: Double): Unit = if (media.nonEmpty) webMedia.start = seconds
  /** Subtitle files beside the source, each a `<track>` of WebVTT (SubRip made so) on the element (WebTracks). */
  def setMediaSidecars(sidecars: List[everyui.component.MediaSidecar]): Unit = if (media.nonEmpty) webMedia.sidecars(sidecars)
  def setMediaPlaying(playing: Boolean): Unit = if (media.nonEmpty) webMedia.play(playing)
  def setMediaLoop(loop: Boolean): Unit = media.foreach(_.loop = loop)
  def setMediaMuted(muted: Boolean): Unit = media.foreach(_.muted = muted)
  def setMediaVolume(volume: Double): Unit = media.foreach(_.volume = math.min(1.0, volume)) // a page cannot boost
  def setMediaRate(rate: Double): Unit = media.foreach(_.playbackRate = rate)
  def mediaRates(): Boolean = true
  /** Whether the media has enough in hand to play to its end without stopping, as the browser judges it: its
    * `canplaythrough` (HAVE_ENOUGH_DATA). A `Backdrop` waits for it before its video takes the picture's place. */
  def mediaPlaysThrough(): Boolean = media.exists(_.readyState.asInstanceOf[Int] >= 4)
  /** The centre of a surround source folded to stereo `db` dB over the usual, through Web Audio where the page may hear
    * it (CenterFold), and whether that can be and is. */
  def setMediaCenterMix(db: Double): Unit = if (media.nonEmpty) webMedia.centerMix(everyui.audio.Downmix.clamp(db))
  def mediaCenterMixes(): Boolean = media.nonEmpty && webMedia.centerMixes
  def mediaCenterMixing(): Boolean = media.nonEmpty && webMedia.centerMixing
  /** Voice clarity and night mode, 0 to 1 each, in the same Web Audio graph as the centre ([[ListeningNodes]]): where
    * the centre can be mixed, and heard once the sound is taken into it. */
  def setMediaAids(clarity: Double, night: Double): Unit =
    if (media.nonEmpty) webMedia.aids(everyui.audio.VoiceClarity.clamp(clarity), everyui.audio.NightMode.clamp(night))
  def mediaAidsSupported(): Boolean = media.nonEmpty && webMedia.centerMixes
  def mediaAidsHeard(): Boolean = media.nonEmpty && webMedia.aidsHeard
  // what hls.js holds ahead; the browser's own player cannot be told
  def setMediaBuffering(named: String): Unit = if (media.nonEmpty) webMedia.buffering = named
  // the browser keeps what its own cache allows, and a page has no other store for a clip
  def setMediaCached(cached: Boolean): Unit = ()
  def mediaBuffering(): Boolean = media.nonEmpty && webMedia.waiting
  // what hls.js has measured; the browser's own player does not count
  def mediaBandwidth(): Long = if (media.nonEmpty) webMedia.bandwidth else 0L
  // only a video element carries a frame size; an audio one answers nothing
  def mediaSize(): (Double, Double) = media.map(_.asInstanceOf[js.Dynamic]).map { m =>
    val w = m.selectDynamic("videoWidth")
    val h = m.selectDynamic("videoHeight")
    if (js.isUndefined(w) || js.isUndefined(h)) (0.0, 0.0)
    else (w.asInstanceOf[Double], h.asInstanceOf[Double])
  }.getOrElse((0.0, 0.0))
  // the browser lists the tracks a file carries; `audioTracks` is not in every engine, so a missing list is no list
  /** The words on screen: "" here, where the browser draws the showing text track itself. */
  def mediaCues(): String = ""
  def mediaCueList(): List[everyui.component.MediaCue] = Nil
  // hls.js says what it retries; a `video` retries by itself and says nothing of it
  def mediaRetry(): Option[everyui.component.MediaRetry] = if (media.nonEmpty) webMedia.retry else None
  // nothing here shows what is playing, or hears it
  def setNowPlaying(about: everyui.component.NowPlaying): Unit = ()
  def setMediaSpectrum(on: Boolean): Unit = ()
  def mediaBands(): List[Double] = Nil
  /** Whether it plays on in a corner of the screen while the app shows something else: never of a player here. */
  def mediaInCorner(): Boolean = false

  // ---- a page of the web (Nodes.web): an iframe, told things and heard through a WebFrame ----
  private[render] var webFrame: WebFrame = null
  def setWebSource(url: String): Unit = if (webFrame != null) webFrame.source(url)
  // the browser says who is asking, and a page cannot be told otherwise
  def setWebAgent(agent: String): Unit = ()
  def setWebSandbox(flags: Option[Set[String]]): Unit = if (webFrame != null) webFrame.sandbox(flags)
  /** The frame itself drawn clear rather than on its ground, so a transparent page shows what is behind it. */
  def setWebClear(clear: Boolean): Unit = if (webFrame != null) webFrame.drawClear(clear)
  /** What the frame is drawn on where it is not clear (WebView's: the theme's until the page has loaded, then black). */
  def setWebGround(ground: everyui.Color): Unit = if (webFrame != null) webFrame.drawOn(ground.toHex)
  // the page told loaded as its frame's `load` comes (the browser says no first paint of a frame)
  def webReportsLoads(): Boolean = webFrame != null
  def onWebPainted(f: () => Unit): Unit = ()
  def onWebLoaded(f: () => Unit): Unit = if (webFrame != null) webFrame.onLoaded(f)
  // where the page has gone, what it may go to, a profile of its own (WebView.address, stopAt, fresh): a frame of another
  // origin tells its page none of it, and has the browser's own cookies
  def onWebAddress(f: String => Unit): Unit = ()
  // whether its page has the keyboard (WebView.focusedPage): its frame the page's focused element (FrameFocus)
  def onWebFocus(f: () => Unit): Unit = if (webFrame != null) webFrame.onFocus(f)
  def webHasFocus(): Boolean = webFrame != null && webFrame.focused
  // the page given the keyboard (WebView.focusPage); the browser takes it back itself, as the page's focus moves
  def webTakesFocus(): Boolean = webFrame != null
  def focusWeb(on: Boolean): Unit = if (on && webFrame != null) webFrame.focus()
  def setWebStopAt(f: Option[String => Boolean]): Unit = ()
  def setWebFresh(on: Boolean, refused: String => Unit): Unit = ()
  def runWebScript(script: String): Unit = if (webFrame != null) webFrame.run(script)
  def onWebMessage(f: String => Unit): Unit = if (webFrame != null) webFrame.hear(f)
  def setWebHearSandboxed(on: Boolean): Unit = if (webFrame != null) webFrame.hearSandboxed(on)
  def askWeb(id: Int, request: String): Boolean = webFrame != null && webFrame.ask(id, request)
  def onWebReply(f: (Int, String) => Unit): Unit = if (webFrame != null) webFrame.hearReplies(f)
  def onWebFrameMessage(f: Option[(String, String) => Unit]): Unit = if (webFrame != null) webFrame.nested(f)
  // a download from the page (WebView.onDownload): the browser saves a frame's itself, as its sandbox allows ("allow-downloads"), and tells the app nothing
  def onWebDownload(f: everyui.component.WebDownload => Unit): Unit = ()
  def releaseWeb(): Unit = if (webFrame != null) webFrame.release()

  // ---- a rich document's editing surface (Nodes.richEditor): a WebRichEditor ----
  private[render] var richEditor: WebRichEditor = null
  def setRichDoc(doc: everyui.rich.RichDoc, selection: everyui.rich.RichRange): Unit =
    if (richEditor != null) richEditor.draw(doc, selection)
  def setRichLook(look: everyui.rich.RichLook, placeholder: String, readOnly: Boolean): Unit =
    if (richEditor != null) richEditor.look(look, placeholder, readOnly)
  /** A suggestion drawn dimmed after `at` (`WebRichEditor.setGhost`); no lines takes it away. */
  def setRichGhost(at: everyui.rich.RichPos, lines: List[String]): Unit =
    if (richEditor != null) richEditor.setGhost(at, lines)
  def onRichInput(f: everyui.rich.RichInput => Unit): Unit = if (richEditor != null) richEditor.hear(f)
  def onRichKeys(f: everyui.event.KeyEvent => Boolean): Unit = if (richEditor != null) richEditor.keyed(f)
  def onRichHeight(f: Double => Unit): Unit = if (richEditor != null) richEditor.heights(f)
  def focusRich(selection: everyui.rich.RichRange): Unit = if (richEditor != null) richEditor.focus(selection)
  def richSelection(): Option[everyui.rich.RichRange] = Option(richEditor).map(_.selection())

  // ---- an embed (everyui.component.Embed, Nodes.embed): the guest runs in this page, drawing into this element ----
  private[render] var embedSite: everyui.component.EmbedSite = null
  private var embedHearing: List[() => Unit] = Nil

  def embedId(): String = el.id
  /** Every embed of a site shares the page's one copy of its guest. */
  def embedRuntime(): String = if (embedSite == null) el.id else "web:" + embedSite.name
  def embedSend(message: String): Unit = if (embedSite != null) WebGuests.send(embedSite.name, message)
  def onEmbedMessage(f: String => Unit): Unit =
    if (embedSite != null) embedHearing = WebGuests.listen(embedSite.name, f) :: embedHearing
  /** The page's focus taken out of the guest as the app's leaves it; the guest puts it in itself as it arrives. */
  def focusEmbed(on: Boolean): Unit = {
    val active = dom.document.activeElement
    if (!on && active != null && el.contains(active)) active.asInstanceOf[html.Element].blur()
  }
  def onEmbedFocus(f: Boolean => Unit): Unit = {
    el.addEventListener("focusin", (_: dom.FocusEvent) => f(true))
    el.addEventListener("focusout", (e: dom.FocusEvent) => {
      val to = e.relatedTarget
      if (to == null || !el.contains(to.asInstanceOf[dom.Node])) f(false)
    })
  }
  def releaseEmbed(): Unit = {
    embedHearing.foreach(stop => stop())
    embedHearing = Nil
  }

  /** What to hear and read this in: chosen as an HLS stream opens through hls.js; the browser's own player chooses
    * its own. */
  def setMediaLanguages(audio: String, text: String): Unit = if (media.nonEmpty) webMedia.languages(audio, text)

  /** What hls.js decoded, and the last error. */
  def mediaDiagnostics(): everyui.component.MediaDiagnostics =
    if (media.nonEmpty) webMedia.diagnostics else everyui.component.MediaDiagnostics()

  def mediaTracks(): List[everyui.component.MediaTrack] = if (media.nonEmpty) webMedia.tracks else Nil
  def selectMediaTrack(kind: String, id: String): Unit = if (media.nonEmpty) webMedia.select(kind, id)
  // a browser has no device setting to follow (`Captions`): the device's is none
  def setMediaText(choice: everyui.component.TextChoice): Unit = if (media.nonEmpty) {
    if (CaptionAccess.supported()) {
      textChoice = choice
      if (captionWatch.isEmpty) captionWatch = Some(CaptionAccess.listen(() => showCaptions()))
      // (the tracks are known only once the stream has opened, and more may come by the time it plays)
      if (!captionsAsked) {
        captionsAsked = true
        List("loadedmetadata", "playing").foreach(el.addEventListener(_, (_: dom.Event) => if (captionWatch.nonEmpty) showCaptions()))
      }
      showCaptions()
    }
    else webMedia.select(everyui.component.MediaTrack.Text, everyui.component.TextChoice.asTrack(choice).getOrElse(""))
  }
  // on a TV that tells its caption switch: the track the app chose, or none, or until it chooses the device's
  private var textChoice: everyui.component.TextChoice = everyui.component.TextChoice.TextFromDevice
  private var captionWatch: Option[() => Unit] = None
  private var captionsAsked = false
  private def showCaptions(): Unit = webMedia.select(everyui.component.MediaTrack.Text,
    everyui.text.Captions.choose(textChoice, CaptionAccess.device(), webMedia.tracks).getOrElse(""))
  def setMediaCover(cover: Boolean): Unit = el.style.setProperty("object-fit", if (cover) "cover" else "contain")
  def setMediaDirect(direct: Boolean): Unit = ()
  // an effect (AudioPlayer.effect) plays here as any sound does, mixed with the rest
  def setMediaEffect(effect: Boolean): Unit = ()
  // where it was asked to start until the player has played on from there (ResumeSeek), so a checkpoint taken as it
  // opens saves that rather than 0
  def getMediaPosition(): Double = if (media.nonEmpty) webMedia.position else 0.0
  // a browser answers NaN until the metadata is in, and Infinity for a live stream: neither is a length
  def getMediaDuration(): Double =
    media.map(_.duration.asInstanceOf[Double]).filter(d => !d.isNaN && !d.isInfinite && d > 0.0).getOrElse(0.0)
  def seekMedia(seconds: Double): Unit = if (media.nonEmpty) webMedia.seek(seconds)
  def onMediaEvent(f: String => Unit): Unit = if (media.nonEmpty) {
    el.addEventListener("playing", (_: dom.Event) => f("ready"))
    el.addEventListener("ended", (_: dom.Event) => webMedia.ended(f))
    webMedia.listen(f)
  }
  def releaseMedia(): Unit = {
    captionWatch.foreach(stop => stop())
    captionWatch = None
    setMediaSource("")
  }

  /** The picture in one colour, its transparency kept: the box painted the colour through the picture as a mask, and
    * the picture itself drawn out of sight. */
  def setTint(hex: String): Unit = {
    tint = WebFeatures.colour(hex)
    if (moving != null) moving.tinted(tint)
    masked()
  }
  // the tint, and the picture masked by it as it is now (none until it has a source, which masks it as it comes)
  private var tint = ""
  private def masked(): Unit = {
    val source = Option(el.getAttribute("src")).getOrElse("")
    // (stopped, the canvas over it draws it in the tint)
    val covered = moving != null && moving.covers
    val tinted = tint.nonEmpty && !covered
    styled("background-color", if (tinted && source.nonEmpty) tint else "transparent")
    el.style.setProperty("object-position", if (tinted || covered) RenderNode.outOfBox else "")
    List("mask", "-webkit-mask").foreach { p =>
      el.style.setProperty(p + "-image", if (tinted && source.nonEmpty) "url(\"" + source + "\")" else "none")
      el.style.setProperty(p + "-size", "100% 100%")
    }
  }

  /** What the element is to a screen reader or a crawler: its ARIA role, a heading's level, its name. */
  def setSemantics(role: String, level: Int, label: String): Unit = {
    // (one as it was is not written again: a row whose label follows a clock writes its label alone)
    def attribute(name: String, value: String): Unit =
      if (value.isEmpty) el.removeAttribute(name) else if (el.getAttribute(name) != value) el.setAttribute(name, value)
    attribute("role", role)
    attribute("aria-level", if (role == "heading" && level > 0) level.toString else "")
    attribute("aria-label", label)
    attribute("aria-modal", if (modal && RenderNode.dialogRoles.contains(role)) "true" else "")
  }
  // whether it is up as a dialog over all else (`setModal`)
  private var modal = false
  /** Put up over everything, what is under it out of reach (`Modal`): `aria-modal`, where it is a dialog by its role. */
  def setModal(on: Boolean): Unit = {
    modal = on
    if (on && RenderNode.dialogRoles.contains(el.getAttribute("role"))) el.setAttribute("aria-modal", "true")
    else el.removeAttribute("aria-modal")
  }

  /** Whether what it holds is wrong (`aria-invalid`); why is said in its description (`Component.invalid`). */
  def setInvalid(on: Boolean): Unit =
    if (on) el.setAttribute("aria-invalid", "true") else el.removeAttribute("aria-invalid")
  /** Whether it is being updated (`aria-busy`). */
  def setUpdating(on: Boolean): Unit = if (on) el.setAttribute("aria-busy", "true") else el.removeAttribute("aria-busy")

  /** Where a slider stands (`aria-valuenow`, its range and its words), whether a switch is on (`aria-checked`),
    * whether a toggle button is pressed (`aria-pressed`), whether what a button opens is open (`aria-expanded`),
    * whether a row is chosen (`aria-selected`), which way a column header sorts (`aria-sort`), and whether it is the
    * current one of its set (`aria-current`). */
  def setSemanticState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                       expanded: Option[Boolean], selected: Option[Boolean], sort: String,
                       current: Boolean, description: String): Unit = {
    // (a node never given any of these has none to take away: a button's own, none of them, went through them all)
    if (stateWritten || range.nonEmpty || checked.nonEmpty || expanded.nonEmpty || selected.nonEmpty || sort.nonEmpty ||
      current || description.nonEmpty) {
      stateWritten = true
      writeState(range, checked, expanded, selected, sort, current, description)
    }
  }
  // whether any of the states above has been written
  private var stateWritten = false
  private def writeState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                         expanded: Option[Boolean], selected: Option[Boolean], sort: String, current: Boolean,
                         description: String): Unit = {
    def attribute(name: String, value: Option[String]): Unit = value match {
      case Some(v) => el.setAttribute(name, v)
      case None => el.removeAttribute(name)
    }
    attribute("aria-valuenow", range.map(_.now.toString))
    attribute("aria-valuemin", range.map(_.min.toString))
    attribute("aria-valuemax", range.map(_.max.toString))
    attribute("aria-valuetext", range.map(_.text))
    // a button's checked is whether it stays pressed (a toggle button), a switch's whether it is on
    val button = el.getAttribute("role") == "button"
    attribute("aria-checked", if (button) None else checked.map(_.toString))
    attribute("aria-pressed", if (button) checked.map(_.toString) else None)
    attribute("aria-expanded", expanded.map(_.toString))
    attribute("aria-selected", selected.map(_.toString))
    attribute("aria-sort", if (sort.isEmpty) None else Some(sort))
    attribute("aria-current", if (current) Some("true") else None)
    attribute("aria-description", if (description.isEmpty) None else Some(description))
  }

  /** The focus landed here: the page's own focus put on this element too, so a screen reader follows it and reads it
    * by its role and label (setSemantics), while the keys are still heard by the app (`onKey`, on the document). The
    * element is focusable only while it holds it (tabindex -1, out of the browser's Tab order, so a click elsewhere
    * focuses it no more than before), draws no outline of the browser's (the app draws its own) and scrolls nothing.
    * A field, an editor or an embed takes the page's focus itself, and a frame or a password manager's menu holding
    * it keeps it; once a key being pressed has done what it does (`afterKey`). */
  /** A ring in `hex` round the element, outside its box, where the focus layer draws one for it (`Focus.ring`), `width`
    * wide and `offset` outside it (2.5 and 2 where negative); "" takes it away. */
  def setFocusRing(hex: String, radius: Double, width: Double, offset: Double): Unit =
    if (hex.isEmpty) {
      el.style.removeProperty("outline")
      el.style.removeProperty("outline-offset")
    }
    else {
      el.style.outline = (if (width < 0.0) "2.5" else width.toString) + "px solid " + WebFeatures.colour(hex)
      el.style.setProperty("outline-offset", (if (offset < 0.0) "2" else offset.toString) + "px")
    }

  /** What a reader that reads no tree of its own is told as the focus lands here (`everyui.access.Spoken`): nothing
    * here, where the reader reads the platform's own tree (`accessibleFocus`), but on a TV whose text to speech says only
    * what it is told (`AppHost.speaks`). */
  def readerFocus(describer: () => String, spoken: () => String): Unit =
    AppHosts.current.filter(_.speaks).foreach(_.speak(spoken(), cut = true))
  def accessibleFocus(click: () => Unit, name: () => String): Unit = RenderNode.afterKey(() => {
    val active = dom.document.activeElement
    // (what held it for the app until now, inside this one it may be, a tab's close button: let go of here, so the
    // browser's focus is on nothing, and it is no field of its own to leave it with)
    val released = if (RenderNode.reading eq el) null else RenderNode.reading
    if (released != null) RenderNode.release()
    val takes = RenderNode.editable(el) || el.hasAttribute("data-everyui-embed") ||
      el.querySelector("input, textarea, select, [contenteditable], [data-everyui-embed]") != null
    val holds = active != null && el.contains(active) && !(active eq released)
    if (WebFeatures.connected(el) && !takes && !holds && RenderNode.embedOf(active) != "field") {
      if (!(RenderNode.reading eq el) && !el.hasAttribute("tabindex")) {
        RenderNode.reading = el
        el.setAttribute("tabindex", "-1")
        el.setAttribute("data-everyui-held", "")
      }
      el.asInstanceOf[js.Dynamic].focus(js.Dynamic.literal(preventScroll = true))
    }
  })

  /** The row under a list's cursor (`VirtualList`) said to a screen reader as the list's active one
    * (`aria-activedescendant`), the page's focus staying on the list: where the list is one a reader moves through so
    * (a list box, a tree, a grid); else, as a list of a conversation, its words said aloud (`Platform.announce`). */
  def setActiveRow(row: RenderNode, name: () => String): Unit = el.getAttribute("role") match {
    case "listbox" | "tree" | "grid" | "treegrid" =>
      if (row.el.id.isEmpty) {
        RenderNode.rowIds += 1
        row.el.id = "everyui-row-" + RenderNode.rowIds
      }
      // set afresh, so the same element showing another row (scrolled into its place) is said again
      el.removeAttribute("aria-activedescendant")
      el.setAttribute("aria-activedescendant", row.el.id)
    case _ => Platform.announce(name())
  }

  /** A field that offers completions (`on`) said to be one (`aria-autocomplete`, the browser's own list of what was
    * typed before turned off where the app has said nothing of autofill), the `list` of them showing as the one it
    * controls (`aria-controls`) and its lit row as its active one (`aria-activedescendant`), the page's focus staying
    * in the field: a screen reader reads the lit choice as the keys move it. */
  def setCompletionList(on: Boolean, list: Option[RenderNode], active: Option[RenderNode], name: () => String): Unit = {
    def id(n: RenderNode): String = {
      if (n.el.id.isEmpty) {
        RenderNode.rowIds += 1
        n.el.id = "everyui-row-" + RenderNode.rowIds
      }
      n.el.id
    }
    if (on) el.setAttribute("aria-autocomplete", "list") else el.removeAttribute("aria-autocomplete")
    if (on && !el.hasAttribute("autocomplete")) {
      el.setAttribute("autocomplete", "off")
      el.setAttribute("data-everyui-completes", "")
    }
    else if (!on && el.hasAttribute("data-everyui-completes")) {
      el.removeAttribute("autocomplete")
      el.removeAttribute("data-everyui-completes")
    }
    list match {
      case Some(l) => el.setAttribute("aria-controls", id(l))
      case None => el.removeAttribute("aria-controls")
    }
    // set afresh, so a row lit again is said again
    el.removeAttribute("aria-activedescendant")
    active.foreach(a => el.setAttribute("aria-activedescendant", id(a)))
  }

  /** A press on it leaves the page's focus where it is (its `mousedown` prevented, which is where a browser moves the
    * focus, for a touch as for a mouse): a list of completions pressed keeps the field's caret, and a phone its
    * keyboard. */
  def holdFocusOnPress(): Unit = el.addEventListener("mousedown", (e: dom.MouseEvent) => e.preventDefault())

  /** An `<img>`'s words for what it shows; empty marks it decoration. */
  def setAlt(text: String): Unit = el.setAttribute("alt", text)

  /** "start", "center" or "end": CSS's own logical values, so the page's direction resolves them. */
  /** A shadow behind the letters, as CSS draws one; an empty colour, none. */
  // an edge as the Flutter screensaver draws one: eight hard copies of the letters about them, no blur
  def setTextOutline(width: Double, hex: String): Unit =
    el.style.setProperty("text-shadow", if (hex.isEmpty) "none" else List((-0.8, -0.8), (0.8, -0.8), (-0.8, 0.8), (0.8, 0.8),
      (0.0, -1.0), (0.0, 1.0), (-1.0, 0.0), (1.0, 0.0)).map(p => s"${p._1 * width}px ${p._2 * width}px 0 ${WebFeatures.colour(hex)}").mkString(", "))

  def setTextShadow(x: Double, y: Double, blur: Double, hex: String): Unit =
    el.style.setProperty("text-shadow", if (hex.isEmpty) "none" else s"${x}px ${y}px ${blur}px ${WebFeatures.colour(hex)}")

  def setTextAlign(align: String): Unit = el.style.textAlign = align
  /** Which way the words run: "" the page's, "auto" their own (the first letter with a direction), "ltr" or "rtl". */
  def setTextDirection(value: String): Unit = if (value.isEmpty) el.removeAttribute("dir") else el.setAttribute("dir", value)
  /** A word too long for its line broken where it must be (a URL, a path), so it never runs past the box. */
  def setWrapAnywhere(on: Boolean): Unit =
    el.style.setProperty("overflow-wrap", if (on) WebFeatures.wrapAnywhere else "")
  /** Words cut by the platform itself as it draws them (Qt's layer): not through this here, where the page cuts a line
    * at its end itself (`Platform.cutsAtLimit`) and `TextView` measures and cuts the rest, so it takes no cut (false). */
  def setTextCut(width: Double, lines: Int, side: String): Boolean = false
  /** Whether the platform's own cut (`setTextCut`) cut the words short: never here. */
  def textElided(): Boolean = false
  /** Words cut short to fit (`TextView.maxWidth`, `maxLines`) held to their room by the page until the cut is made
    * (TextFit). */
  /** Whether words held to a limit (`setTextLimit`) wrap at it here: they do. */
  def wrapsToLimit(): Boolean = true
  def setTextLimit(width: Double, lines: Int): Unit = if (lines > 0 || width != limitWidth || lines != limitLines) {
    limitWidth = width
    limitLines = lines
    TextFit.limit(el, width, lines)
  }
  // the limit last set (none at first), so the same set again writes nothing (a limit of lines is written each time: its
  // height follows the line height)
  private var limitWidth = 0.0
  private var limitLines = 0
  /** Words that wrap measured whole on one line, and wrapped only at the limit they are held to (`setTextLimit`), not at
    * the width of what holds them: a label in a box sized to it would otherwise be squeezed with it word by word. */
  def setTextWhole(on: Boolean): Unit =
    if (on) el.style.width = WebFeatures.maxContent else if (el.style.width == WebFeatures.maxContent) el.style.width = ""
  /** Whether the words measure as they will be drawn: on the page, in a face that has loaded (TextFit); `ready` once a
    * face they wait for has. */
  def textMeasurable(ready: () => Unit): Boolean = TextFit.ready(el, ready)

  // what a guess at the words' width measures them in (`textWidthGuess`): the face, weight and size as set, whether the
  // face is the page's own (set on none), the slant and the spacing, and whether something the canvas does not follow
  // is set (variable axes, optical sizing)
  private var guessFont = ""
  private var guessDefault = true
  private var guessItalic = false
  private var guessSpacing = 0.0
  private var guessOff = false

  /** How wide the words are on one line, worked out on a canvas without the page laying anything out, in the app's
    * units; -1 where it cannot be (no size set yet, axes set, words on more than one line, not on the page). For telling
    * words that surely fit from those to be measured on the page (`TextView`): a guess, not a measure. */
  def textWidthGuess(): Double =
    if (guessFont.isEmpty || guessOff || !WebFeatures.connected(el)) -1.0
    else {
      val words = el.textContent
      if (words.contains("\n")) -1.0
      else {
        val font = (if (guessItalic) "italic " else "") +
          (if (guessDefault) guessFont + RenderNode.pageFamily(el) else guessFont)
        val ctx = RenderNode.guessing
        if (ctx.font != font) ctx.font = font
        ctx.measureText(words).width + guessSpacing * words.length
      }
    }

  /** An `<input>`'s contents. */
  def getValue(): String = el match {
    case i: html.Input => i.value
    case t: html.TextArea => t.value
    case s: html.Select => s.value
    case _ => ""
  }
  def setValue(value: String): Unit = el match {
    case i: html.Input => i.value = value
    case t: html.TextArea => t.value = value
    case s: html.Select => s.value = value
    case _ => ()
  }
  private var listColors: Option[(String, String)] = None
  /** A drop-down's choices (`Nodes.select`), each answering with its index as its value. */
  def setOptions(labels: List[String]): Unit = {
    val chosen = getValue()
    el.textContent = ""
    labels.zipWithIndex.foreach { case (label, i) =>
      val option = dom.document.createElement("option").asInstanceOf[html.Option]
      option.value = i.toString
      option.textContent = label
      listColors.foreach { case (background, text) =>
        option.style.backgroundColor = background
        option.style.color = text
      }
      el.appendChild(option)
    }
    setValue(chosen)
  }
  /** A drop-down's look: its words set in `inset` from its edges (the select fills its box, so a click anywhere on it
    * opens it and its list lines up with it), and its open list in the theme's colours (`"#rrggbb"`), for the page's
    * rules (`RenderNode.selectStyle`): its options on `background` in `text`, the one under the pointer or the keys on
    * `highlight`, the chosen one in `chosen`, the list's edge `edge`. The browser is told whether the list is dark
    * (`color-scheme`), for what it draws of its own: a select's own background is clear, which left its list white
    * under the theme's light words. */
  def setDropDown(background: String, text: String, highlight: String, chosen: String, edge: String,
                  inset: Double): Unit = {
    // (both sides alike, so left and right: `padding-inline` is Chromium 87's)
    el.style.paddingLeft = inset.toString + "px"
    el.style.paddingRight = inset.toString + "px"
    el.style.setProperty("--everyui-list", background)
    el.style.setProperty("--everyui-list-text", text)
    el.style.setProperty("--everyui-list-lit", highlight)
    el.style.setProperty("--everyui-list-chosen", chosen)
    el.style.setProperty("--everyui-list-edge", edge)
    // (each option's own, where there are no custom properties: Chromium 49)
    if (!WebFeatures.customProperties) {
      listColors = Some((background, text))
      val options = el.getElementsByTagName("option")
      (0 until options.length).foreach { i =>
        val o = options(i).asInstanceOf[html.Element]
        o.style.backgroundColor = background
        o.style.color = text
      }
    }
    el.style.setProperty("color-scheme", if (RenderNode.light(background)) "light" else "dark")
  }
  def setPlaceholder(text: String): Unit = el.setAttribute("placeholder", text)
  /** What the keyboard's enter key says it does ("done", "search", "next", "go", "send"). */
  def setInputAction(action: String): Unit = el.setAttribute("enterkeyhint", action)
  // whether the field was made for a secret: a password hint hides what is typed, and dropping the hint does not show it
  private var madeSecret: Option[Boolean] = None

  /** What the field asks for, by its `autocomplete` token (`everyui.component.types.Autofill.token`), in `section`
    * ("shipping", "billing", or the app's own name for a group), named `name` (else by the token), and for a username
    * whether it offers passkeys too (`webauthn`). The browser's autofill and a password manager go by the
    * `autocomplete`, by the `name` and `id` that match it and by a password's type; a phone shows the keyboard for it
    * (`inputmode`: the type otherwise stays text, which keeps the caret and the selection the page's to set). "off"
    * keeps them all out (a search box, notes, a guest's name), with the markers 1Password, LastPass, Bitwarden and
    * Dashlane go by; "" says nothing. `numeric` asks for a phone's number pad whatever the token, a password's too. */
  def setAutofill(asked: String, section: String, name: String, passkey: Boolean, literal: Boolean,
    numeric: Boolean): Unit = {
    def attribute(key: String, value: String): Unit =
      if (value.isEmpty) el.removeAttribute(key) else el.setAttribute(key, value)
    // a code of letters and digits is a one-time code to the browser, typed on the whole keyboard
    val lettered = asked == "one-time-code-text"
    val token = if (lettered) "one-time-code" else asked
    val off = token == "off"
    val known = token.nonEmpty && !off
    val group = if (section.isEmpty || !known) "" else if (section == "shipping" || section == "billing") section + " "
      else "section-" + section + " "
    attribute("autocomplete", if (token.isEmpty) "" else group + token + (if (passkey && known) " webauthn" else ""))
    val named = if (name.nonEmpty) name else if (known) token else ""
    if (named.nonEmpty) {
      el.setAttribute("name", named)
      // an id kept once given, so a manager that saw the field knows it again; two asking the same are kept apart
      if (name.nonEmpty) el.id = name else if (el.id.isEmpty) el.id = RenderNode.fieldId(token)
    }
    el match {
      case i: html.Input =>
        if (madeSecret.isEmpty) madeSecret = Some(i.`type` == "password")
        i.`type` = if (madeSecret.contains(true) || token == "current-password" || token == "new-password") "password" else "text"
      case _ => ()
    }
    attribute("inputmode", if (numeric) "numeric" else token match {
      case "email" => "email"
      case "tel" => "tel"
      case "url" => "url"
      case "one-time-code" | "cc-number" | "cc-csc" => if (lettered) "" else "numeric"
      case _ => ""
    })
    // what is typed as it is meant, not as the phone would correct it: what these fill, or a field held
    // literal or numeric
    val asTyped = literal || numeric ||
      Set("username", "email", "url", "current-password", "new-password", "one-time-code").contains(token)
    attribute("spellcheck", if (asTyped) "false" else "")
    attribute("autocapitalize", if (asTyped) "none" else "")
    attribute("autocorrect", if (asTyped) "off" else "")
    List("data-1p-ignore", "data-lpignore", "data-bwignore").foreach(a => attribute(a, if (off) "true" else ""))
    attribute("data-form-type", if (off) "other" else "")
  }
  /** A form's sending (`Nodes.form`): Enter in one of its fields, or a password manager clicking its submit button.
    * The page is never sent anywhere; `f` is told instead. */
  def onSubmit(f: () => Unit): Unit = el.addEventListener("submit", (e: dom.Event) => {
    e.preventDefault()
    f()
  })
  /** A form is done with (`everyui.form.Form`): accepted, its fields leave the page, which the browser and the password
    * managers take as a sign-in done and offer to save; given up, nothing more is said. */
  def formDone(saved: Boolean): Unit =
    if (saved) el.querySelectorAll("input, textarea").foreach(f => if (f.parentNode != null) f.parentNode.removeChild(f))
  /** The account a password-only step is for: a hidden username field in the form, which the managers save the
    * password against. Empty takes it away. */
  def setHiddenUsername(username: String): Unit = {
    val existing = el.querySelector("input[data-everyui-username]")
    if (username.isEmpty) {
      if (existing != null) {
        if (tail eq existing) tail = existing.nextElementSibling
        el.removeChild(existing)
      }
    }
    else {
      val field = if (existing != null) existing.asInstanceOf[html.Input] else {
        val made = dom.document.createElement("input").asInstanceOf[html.Input]
        made.`type` = "text"
        made.name = "username"
        made.setAttribute("autocomplete", "username")
        made.setAttribute("data-everyui-username", "")
        made.setAttribute("aria-hidden", "true")
        made.tabIndex = -1
        made.style.display = "none"
        el.insertBefore(made, tail)
        tail = made
        made
      }
      field.value = username
    }
  }
  /** Every edit, with the new contents: typed (`input`), or filled by the browser or a password manager, which say
    * so with `input` and `change`, or only by Chrome's autofill look (the `everyui-autofill` animation starting); and
    * read again as the field is left, for a value set with no word at all. */
  def onValue(f: String => Unit): Unit = {
    val changed: js.Function1[dom.Event, Unit] = (_: dom.Event) => f(getValue())
    List("input", "change", "blur").foreach(name => el.addEventListener(name, changed))
    // an input method composing words in it, until it commits them (`inputComposing`)
    el.addEventListener("compositionstart", (_: dom.Event) => el.asInstanceOf[js.Dynamic].everyuiComposing = true)
    el.addEventListener("compositionend", (_: dom.Event) => el.asInstanceOf[js.Dynamic].everyuiComposing = false)
    el.addEventListener("animationstart", (e: dom.Event) =>
      if (e.asInstanceOf[js.Dynamic].animationName.asInstanceOf[String] == "everyui-autofill") f(getValue()))
  }
  /** A paste into the field, put to `f` with its words before they land (`Pasting`). */
  def onPaste(f: String => everyui.component.types.PasteAction): Unit = Pasting.listen(el, f)
  /** The pictures and files of a paste into the field, handed to `f` where `wanted` says (`Pasting.files`). */
  def onPasteFiles(wanted: () => Boolean, f: List[everyui.file.PickedFile] => Unit): Unit = Pasting.files(el, wanted, f)
  /** The field taking the keyboard itself (a click, a tap, the browser's own Tab). */
  // focusin, which a rich editor's editable element inside the box sends up as a field sends it of itself
  def onInputFocus(f: () => Unit): Unit = el.addEventListener("focusin", (_: dom.Event) => f())
  /** The field losing the keyboard; and, where the person put the page's focus on nothing, the focus layer's let go of
    * too (`FieldBlur`). */
  def onInputDone(f: () => Unit): Unit = {
    el.addEventListener("blur", (_: dom.Event) => f())
    FieldBlur.watch(el)
  }
  /** Enter in the field, its keyboard's action key; on a touch screen its keyboard put away after, as every platform's
    * is (`Nodes.input`, `everyui.text.ReturnKey`). */
  def onInputAction(f: () => Unit): Unit = {
    el.asInstanceOf[js.Dynamic].everyuiActs = true
    el.addEventListener("keydown", (e: dom.KeyboardEvent) => if (WebFeatures.key(e) == "Enter" && !e.shiftKey) f())
  }
  /** All of what the field holds chosen, so what is typed next replaces it. */
  def selectAllInput(): Unit = el.asInstanceOf[js.Dynamic].select()
  /** All of what the field holds chosen as it takes the keyboard, or not (`SelectOnFocus`). */
  def setSelectOnFocus(on: Boolean): Unit = el match {
    case _: html.Input | _: html.TextArea =>
      if (selecting == null && on)
        selecting = new SelectOnFocus(el, () => selectAllInput(), () => getSelectionStart() == getSelectionEnd())
      if (selecting != null) selecting.on = on
    case _ => ()
  }
  private var selecting: SelectOnFocus = null
  /** Whether an input method is composing words in the field: between its `compositionstart` and `compositionend`
    * (heard from `onValue` on). */
  def inputComposing(): Boolean = el.asInstanceOf[js.Dynamic].everyuiComposing.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false)
  /** Where the field's caret is, counted in the words' UTF-16 units from the start: the start of any selection. */
  def getCaret(): Int = el match {
    case i: html.Input => i.selectionStart
    case t: html.TextArea => t.selectionStart
    case _ => 0
  }
  /** The field's caret put at `at` (as `getCaret` counts), nothing chosen. */
  def setCaret(at: Int): Unit = el match {
    case i: html.Input => i.setSelectionRange(at, at)
    case t: html.TextArea => t.setSelectionRange(at, at)
    case _ => ()
  }
  /** Where what is chosen in the field starts and ends, as `getCaret` counts: the caret, both, where nothing is. */
  def getSelectionStart(): Int = getCaret()
  def getSelectionEnd(): Int = el match {
    case i: html.Input => i.selectionEnd
    case t: html.TextArea => t.selectionEnd
    case _ => 0
  }
  /** `start` to `end` chosen in the field. */
  def setSelection(start: Int, end: Int): Unit = el match {
    case i: html.Input => i.setSelectionRange(start, end)
    case t: html.TextArea => t.setSelectionRange(start, end)
    case _ => ()
  }
  /** `start` to `end` replaced by `words` as if typed, so the browser's undo takes it back: chosen, then the browser's
    * own insertText where it still has it (the one way into a field's undo), else set in place, the field told of it
    * as typing tells it. The caret after the words. */
  def replaceInput(start: Int, end: Int, words: String): Unit = el match {
    case _: html.Input | _: html.TextArea =>
      val was = dom.document.activeElement
      if (!(was eq el)) el.asInstanceOf[html.Element].focus()
      setSelection(start, end)
      val typed = try dom.document.asInstanceOf[js.Dynamic].execCommand("insertText", false, words).asInstanceOf[Boolean]
      catch { case _: Throwable => false }
      if (!typed) {
        el.asInstanceOf[js.Dynamic].setRangeText(words, start, end, "end")
        el.dispatchEvent(new dom.Event("input", new dom.EventInit { bubbles = true }))
      }
    case _ => ()
  }
  /** What is chosen, told as it changes: by the pointer, the keys, typing or the app; once for each change. */
  def onSelection(f: (Int, Int) => Unit): Unit = el match {
    case _: html.Input | _: html.TextArea =>
      var last = (-1, -1)
      val look: js.Function1[dom.Event, Unit] = _ => {
        val now = (getSelectionStart(), getSelectionEnd())
        if (now != last) {
          last = now
          f(now._1, now._2)
        }
      }
      // the field's own selectionchange where the browser has it, and where it does not, what moves the selection
      List("selectionchange", "select", "input", "keyup", "pointerup", "focus").foreach(el.addEventListener(_, look))
    case _ => ()
  }
  /** An embed whose guest paints its ground itself (`Embed.groundByGuest`): nothing to change, its page's clear parts
    * show what is behind already. */
  def setGroundByGuest(on: Boolean): Unit = ()
  /** Passed over by a screen reader, with all it holds (`aria-hidden`): what a dialog covers. */
  def setReaderHidden(hidden: Boolean): Unit =
    if (hidden) el.setAttribute("aria-hidden", "true") else el.removeAttribute("aria-hidden")
  /** Out of use, or back in it: a screen reader hears so (`aria-disabled`), and a field keeps its words and its caret
    * but takes no typing (read-only, which unlike disabled leaves it where the focus can reach it). */
  def setDisabled(disabled: Boolean): Unit = {
    if (disabled) el.setAttribute("aria-disabled", "true") else el.removeAttribute("aria-disabled")
    fieldDisabled = disabled
    el match {
      case i: html.Input => i.readOnly = disabled || fieldReadOnly
      case t: html.TextArea => t.readOnly = disabled || fieldReadOnly
      case _ => ()
    }
  }
  /** Read-only, or editable again: a field shows its words, which can be chosen and copied, but takes no typing and
    * no paste (the readonly attribute, which a screen reader hears); unlike disabled it is not out of use. */
  def setReadOnly(on: Boolean): Unit = {
    fieldReadOnly = on
    if (on) el.setAttribute("aria-readonly", "true") else el.removeAttribute("aria-readonly")
    el match {
      case i: html.Input => i.readOnly = on || fieldDisabled
      case t: html.TextArea => t.readOnly = on || fieldDisabled
      case _ => ()
    }
  }
  /** Whether a box of lines keeps a scroll its words cannot take while they overflow (`ScrollChain.Contain`): the
    * browser's `overscroll-behavior: contain`, where `auto`, its default, passes it on to the page. */
  /** A box of lines' words' height as its field lays them out (Qt's alone): never told here, where a TextView measures
    * them as the field draws them. */
  def onWordsHeight(f: Double => Unit): Unit = ()
  /** Where a box of lines' caret is in its box: (0, 0) here, where the platform's field has no caret of its own, or
    * the browser follows it itself. */
  def caretLine(show: Boolean): (Double, Double) = (0.0, 0.0)

  def setScrollContained(on: Boolean): Unit = el.style.setProperty("overscroll-behavior", if (on) "contain" else "")
  private var fieldDisabled: Boolean = false
  private var fieldReadOnly: Boolean = false
  /** Give the field the keyboard, or take it away. */
  // never taken back from something the app did not make (a password manager's menu, a frame) while the page's focus
  // is in it
  def focusInput(on: Boolean): Unit =
    if (on && dom.document.activeElement != el && RenderNode.embedOf(dom.document.activeElement) != "field")
      RenderNode.afterKey(() => el.focus())
    else if (!on && dom.document.activeElement == el) {
      FieldBlur.blurring = true
      try el.blur() finally FieldBlur.blurring = false
    }

  private var rotation: Double = 0.0
  private var edge: String = ""
  private var drop: String = ""
  private var textColor: String = ""
  private var textFilled: Boolean = false

  private def px(value: String): Double =
    if (value == null) 0.0 else value.stripSuffix("px").toDoubleOption.getOrElse(0.0)
}

object RenderNode {
  // the roles `aria-modal` is a word of
  private val dialogRoles: Set[String] = Set("dialog", "alertdialog")
  // where an `img` draws its picture for none of it to be seen, what draws it instead being in or over its box
  private val outOfBox: String = "-100000px 0"

  // whether any child of `box` is turned (its `transform` a rotation other than none), as a Ring's window holds its half ring
  private[render] def holdsTurned(box: dom.Element): Boolean = {
    val children = box.children
    (0 until children.length).exists(i => children(i) match {
      case e: html.Element => e.style.transform.contains("rotate(") && !e.style.transform.contains("rotate(0rad)")
      case _ => false
    })
  }
  /** `el`'s child at `index` among its children, or null past them: a box of a video's subtitles laid beside it
    * ([[WebCues]]), or a stopped picture's canvas ([[MovingImage]]), is not one of them, so the app's children are placed
    * where they would be without it. */
  private[render] def childAt(el: dom.Element, index: Int): dom.Element = {
    val all = el.children
    if (WebCues.live == 0 && MovingImage.live == 0) { if (index >= 0 && index < all.length) all(index) else null }
    else {
      var found: dom.Element = null
      var seen = 0
      var i = 0
      while (found == null && i < all.length) {
        val child = all(i)
        if (!child.classList.contains(WebCues.name) && !child.classList.contains(MovingImage.name)) {
          if (seen == index) found = child
          seen += 1
        }
        i += 1
      }
      found
    }
  }

  /** Whether `now` is drawn as `was` in every way but its words, neither a picture: its node can be kept, its words
    * written into it (`reworded`). */
  def rewordable(was: everyui.text.TextRun, now: everyui.text.TextRun): Boolean =
    was.image.isEmpty && now.image.isEmpty && was.copy(text = now.text) == now

  /** `words` written into `node` where it is a text node, or an element holding one alone, rather than a node made for
    * them: whether it was (a node of any other shape is left as it is). Words the same as before write nothing. */
  def reworded(node: dom.Node, words: String): Boolean = {
    val text = if (node.nodeType == dom.Node.TEXT_NODE) node
      else if (node.childNodes.length == 1 && node.firstChild.nodeType == dom.Node.TEXT_NODE) node.firstChild
      else null
    if (text != null && text.nodeValue != words) text.nodeValue = words
    text != null
  }

  /** `node`, drawing run `was`, drawing `now` in its place where the two are one run of a highlighted passage in
    * another wash (`TextRun.rewashed`): its class changed and nothing in it made again, so words selected in it stay
    * selected. Whether it was: not where a colour is not one a class can say (`runClass`). */
  def rewashed(node: dom.Node, was: everyui.text.TextRun, now: everyui.text.TextRun): Boolean =
    everyui.text.TextRun.rewashed(was, now) && node.nodeType == dom.Node.ELEMENT_NODE && {
      val before = runClass(was.color, was.underline, was.strike, was.background, was.mark, was.markLine)
      val after = runClass(now.color, now.underline, now.strike, now.background, now.mark, now.markLine)
      val both = before.nonEmpty && after.nonEmpty
      if (both && before != after) {
        val classes = node.asInstanceOf[html.Element].classList
        classes.remove(before)
        classes.add(after)
      }
      both
    }

  // the rule that takes a scroll's scrollbar away where it has none (`setScrollbarShown`), put in the page once
  private var barRule = false
  private[render] def barless(): Unit = if (!barRule) {
    barRule = true
    PageSheet(".everyui-nobar { scrollbar-width: none; } .everyui-nobar::-webkit-scrollbar { display: none; }")
  }
  // the rule that gives a text node the rest of its starting font (`Nodes.text`), put in the page once
  private var textRule = false
  private[render] def textClass(): Unit = if (!textRule) {
    textRule = true
    PageSheet(".everyui-text { font: 600 32px " + systemFamily + "; }")
  }
  /** How many of the app's nodes are turned or scaled now, by their own transform or a motion's: while none is, a box
    * read is the laid-out one, and nothing is read twice to tell (`transformed`). */
  private[render] var turned: Int = 0
  // the canvas words are guessed at on (`textWidthGuess`), and the page's own face, read once
  private[render] lazy val guessing: dom.CanvasRenderingContext2D = dom.document.createElement("canvas")
    .asInstanceOf[html.Canvas].getContext("2d").asInstanceOf[dom.CanvasRenderingContext2D]
  private var pageFace = ""
  private[render] def pageFamily(el: html.Element): String = {
    if (pageFace.isEmpty) pageFace = dom.window.getComputedStyle(el).fontFamily
    pageFace
  }
  /** Whether a key is being pressed now (`Platform.onKey`): the browser does what the key does by default once the
    * app has heard it, to whatever has the page's focus then. */
  private[render] var inKey: Boolean = false
  /** Whether the app took the last Enter pressed for itself (`Platform.onKey`: a completion chosen, a row editor's
    * commit, a press), which leaves its field's keyboard to it (`Nodes.input`'s Return). */
  private[render] var enterTaken: Boolean = false

  /** `f` once the key being pressed has done what it does, where one is (else at once): the focus put in a field or an
    * editor as a key is heard (a dialog's Enter closing it, the focus going back to the editor it was opened from)
    * would otherwise take the key's own action (Enter's new line) after it. */
  def afterKey(f: () => Unit): Unit = if (inKey) dom.window.setTimeout(() => f(), 0) else f()

  /** The element made focusable to hold the page's focus for the app's (`accessibleFocus`). */
  private[render] var reading: html.Element = null
  // how many rows have been given ids to be a list's active one (`setActiveRow`)
  private[render] var rowIds: Int = 0
  /** `n`'s element's id, given one of its own where it has none (a label, a description shown on the screen). */
  private[render] def idOf(n: RenderNode): String = {
    if (n.el.id.isEmpty) {
      rowIds += 1
      n.el.id = "everyui-row-" + rowIds
    }
    n.el.id
  }

  /** The element that held the page's focus for the app's put back as it was, as the app's focus moves on. */
  private[render] def release(): Unit = if (reading != null) {
    reading.removeAttribute("tabindex")
    reading.removeAttribute("data-everyui-held")
    reading = null
  }

  /** SVG's namespace, which its elements are made in. */
  val svgNs: String = "http://www.w3.org/2000/svg"

  private var descriptions = 0
  /** A new id for an element holding a description (`setDescription`). */
  private def describedId(): String = {
    descriptions += 1
    "everyui-described-" + descriptions.toString
  }

  /** The size the app is drawn at (everyui.theme.UiScale), on a TV in its units (`hostScale`): what a box on the screen,
    * and a place on it, are read over. */
  def drawnAt: Double = everyui.theme.UiScale() * hostScale

  // the size the root is drawn at as the start of its `transform` (`Platform.setUiScale`), where the page has no `scale`
  private[render] var rootScale: String = ""

  /** CSS pixels to one of the app's units before any size chosen (everyui.theme.UiScale): on a TV (`AppHosts`), the
    * screen 540 units tall (`TvUnits`), so 960 by 540 at 1080p as on Android TV and a Roku; 1 in a browser. Measured
    * as the app's root is scaled (`Platform.setUiScale`) and again each time the window changes size: LG's webOS TV
    * Simulator starts the page in a window of no size and gives it the screen after, and a size read once, at the start,
    * left the app laid out at 1 there. */
  def hostScale: Double = hostAt
  private var hostAt: Double = 1.0

  /** `hostScale` measured again, from the window as it is now: whether it changed. */
  private[render] def measureHost(): Boolean = {
    val now = AppHosts.current.fold(1.0)(_ => TvUnits.scale(dom.window.innerHeight.toDouble))
    val changed = now != hostAt
    hostAt = now
    changed
  }

  /** The size `e`'s place is read over: the size drawn at as the first node heard it, kept on the event, so one that
    * changes the size as it is heard (a click on a + that turns it up) is the same place to every node it climbs
    * through, and the one that consumed it is still known for it. */
  def heardAt(e: dom.Event): Double = {
    val kept = e.asInstanceOf[js.Dynamic].everyuiDrawnAt
    if (js.isUndefined(kept)) {
      e.asInstanceOf[js.Dynamic].everyuiDrawnAt = drawnAt
      drawnAt
    }
    else kept.asInstanceOf[Double]
  }

  private val Negative = -1
  private val Reverse = 1
  /** How this browser counts a right-to-left scroll: `Negative`, `Reverse`, or 0 (from the far left), found once on a
    * small scroll of its own. */
  private lazy val rtlScroll: Int = {
    val outer = dom.document.createElement("div").asInstanceOf[html.Div]
    outer.setAttribute("dir", "rtl")
    outer.style.cssText = "position:absolute;top:-100px;width:4px;height:1px;overflow:hidden;visibility:hidden"
    val inner = dom.document.createElement("div").asInstanceOf[html.Div]
    inner.style.cssText = "width:8px;height:1px"
    outer.appendChild(inner)
    dom.document.body.appendChild(outer)
    val kind = if (outer.scrollLeft > 0.0) 0 else {
      outer.scrollLeft = 1.0
      if (outer.scrollLeft < 0.5) Negative else Reverse
    }
    dom.document.body.removeChild(outer)
    kind
  }

  // what `reveal` has laid out, undrawn, until the end of the turn
  private var revealed: List[html.Element] = Nil

  /** Lay out what hides `el` (it, or a container above it, `display: none`) without drawing it, until the end of the
    * script's turn, so its size can be read; whether there was anything to. The sizes a turn asks for are read together
    * (MeasuredFeature), so a hidden panel is laid out once for all of them, and it is hidden again before the frame is
    * drawn. A node not on the page is measured when it is put there. */
  /** Whether `"#rrggbb"` is a light colour (its luminance over half): the words of a dark theme. */
  private[render] def light(hex: String): Boolean = {
    val h = hex.stripPrefix("#")
    h.length >= 6 && {
      def channel(i: Int): Double = Integer.parseInt(h.substring(i, i + 2), 16) / 255.0
      0.2126 * channel(0) + 0.7152 * channel(2) + 0.0722 * channel(4) > 0.5
    }
  }

  // where a node not on the page is measured: on it, out of sight and as wide as anything, under no transform but the
  // one the page may have, which is read off it (its width over what it was given)
  private lazy val offPageHost: html.Element = {
    val d = dom.document.createElement("div").asInstanceOf[html.Element]
    d.style.position = "absolute"
    d.style.left = "-200000px"
    d.style.top = "0px"
    d.style.width = "100000px"
    d.style.height = "0px"
    d.style.visibility = "hidden"
    d.style.pointerEvents = "none"
    d.setAttribute("aria-hidden", "true")
    val app = dom.document.getElementById("app")
    (if (app != null) app else dom.document.body).appendChild(d)
    d
  }

  /** The page's class for a run's colour, its underline and strike, and its wash (a code span's, a little inset, its
    * corners rounded), or its mark (a highlighted passage's wash, flush with the runs beside it, a line of `markLine`
    * along its foot): one class for each look there has been, its rule written the first time it is wanted; "" for a
    * run with none of them, or with a colour not plainly written as one, which is left to the span's own style. Each
    * is `!important`, as a style on the span outranked the page's rules (a link's underline on a hover). A highlighted
    * block of code is a few looks over hundreds of spans, each of which held a style of its own. */
  def runClass(color: String, underline: Boolean, strike: Boolean, background: String, mark: String = "",
               markLine: String = ""): String =
    if ((color.isEmpty && !underline && !strike && background.isEmpty && mark.isEmpty) || !plainColour(color) ||
      !plainColour(background) || !plainColour(mark) || !plainColour(markLine)) ""
    else {
      val key = color + "|" + underline.toString + "|" + strike.toString + "|" + background +
        (if (mark.isEmpty) "" else "|" + mark + "|" + markLine)
      runClasses.get(key) match {
        case Some(name) => name
        case None =>
          val name = "everyui-run-" + runClasses.size.toString
          val lines = List(Option.when(underline)("underline"), Option.when(strike)("line-through")).flatten
          val rule = (if (color.isEmpty) "" else "color:" + WebFeatures.colour(color) + " !important;") +
            (if (lines.isEmpty) "" else "text-decoration:" + lines.mkString(" ") + " !important;") +
            (if (mark.nonEmpty) "background-color:" + WebFeatures.colour(mark) + " !important;" +
              (if (markLine.isEmpty) "" else "box-shadow:inset 0 -2px 0 " + WebFeatures.colour(markLine) + " !important;")
            else if (background.isEmpty) "" else "background-color:" + WebFeatures.colour(background) +
              " !important;padding:0.08em 0.35em !important;border-radius:5px !important;")
          val sheet = runSheet.asInstanceOf[js.Dynamic]
          sheet.insertRule("." + name + "{" + rule + "}", sheet.cssRules.length)
          runClasses(key) = name
          name
      }
    }
  // a colour written into a rule as it is: only the letters, digits and marks a colour is written with, nothing that
  // could end the rule
  private def plainColour(c: String): Boolean = c.forall(ch => ch.isLetterOrDigit || "#(),.% -".indexOf(ch.toInt) >= 0)
  private val runClasses = js.Dictionary.empty[String]
  private lazy val runSheet: dom.CSSStyleSheet = PageSheet("").sheet

  /** Whether `el` can be lent to the page to be measured: not if it is or holds a frame, which would load again. */
  def movable(el: html.Element): Boolean = el.tagName != "IFRAME" && el.querySelector("iframe") == null

  /** The size of `el`, which is not in the page, as it would be laid out: lent to the page for the read, out of sight,
    * and put back where it was. A node out of the page has no box, and read 0 by 0: words measured as a screen was built
    * before it arrived (a column as wide as its widest name) came out as nothing. One made hidden is laid out for the
    * read (the host is out of sight), or it read 0 by 0 and was that size as it was shown. */
  def offPage(el: html.Element): (Double, Double) = {
    everyui.perf.PerfCounters.read()
    val parent = el.parentNode
    val next = el.nextSibling
    val hidden = el.style.display == "none"
    if (hidden) el.style.display = ""
    offPageHost.appendChild(el)
    val r = el.getBoundingClientRect()
    val scale = offPageHost.getBoundingClientRect().width / 100000.0
    if (hidden) el.style.display = "none"
    if (parent != null) parent.insertBefore(el, next) else offPageHost.removeChild(el)
    val at = if (scale > 0.0) scale else 1.0
    (r.width / at, r.height / at)
  }

  def reveal(el: html.Element): Boolean = WebFeatures.connected(el) && el.getClientRects().length == 0 && {
    val before = revealed
    var at: dom.Node = el
    while (at != null && !(at eq dom.document)) {
      val e = at.asInstanceOf[html.Element]
      if (e.style.display == "none") {
        e.style.display = ""
        e.style.visibility = "hidden"
        revealed = e :: revealed
      }
      at = at.parentNode
    }
    if (before.isEmpty && revealed.nonEmpty) Platform.beforePaint(() => hide())
    !(revealed eq before)
  }

  /** `el`, in the page under something hidden (`display: none`), laid out for a read, undrawn, until the frame is
    * drawn, as `reveal` does: found by its styles alone, written and not read, so the reads of a batch (`sizesOf`)
    * follow every reveal rather than each read laying the page out again after the reveal before it. */
  def unhide(el: html.Element): Unit = {
    val before = revealed
    var at: dom.Node = el
    while (at != null && !(at eq dom.document)) {
      val e = at.asInstanceOf[html.Element]
      if (e.style.display == "none") {
        e.style.display = ""
        e.style.visibility = "hidden"
        revealed = e :: revealed
      }
      at = at.parentNode
    }
    if (before.isEmpty && revealed.nonEmpty) Platform.beforePaint(() => hide())
  }

  /** The sizes of `els`, none of them in the page, as `offPage` reads one: all lent to it at once, read, and all put
    * back, so the page is laid out once for them rather than once for each; `meanwhile` (the batch's reads of what is
    * in the page) run before they are put back, so those are read in the same layout. */
  def offPage(els: List[html.Element], meanwhile: () => Unit): List[(Double, Double)] = if (els.isEmpty) {
    meanwhile()
    Nil
  } else {
    everyui.perf.PerfCounters.read()
    // only the outermost are moved: one inside another goes with it, and taken out of it would be read without it
    def within(el: html.Element): Boolean = {
      var at = el.parentNode
      var found = false
      while (at != null && !found) {
        found = els.exists(_ eq at)
        at = at.parentNode
      }
      found
    }
    val moved = els.filterNot(within)
    val places = moved.map(el => (el.parentNode, el.nextSibling, el.style.display == "none"))
    moved.foreach { el =>
      if (el.style.display == "none") el.style.display = ""
      offPageHost.appendChild(el)
    }
    // (one inside another hidden, as an avatar's picture is until it loads, shown for the read as `unhide` shows it)
    els.foreach(el => if (!moved.exists(_ eq el)) unhide(el))
    val boxes = els.map(_.getBoundingClientRect())
    val scale = offPageHost.getBoundingClientRect().width / 100000.0
    val at = if (scale > 0.0) scale else 1.0
    // the rest of the batch read now, with these still lent: the page laid out once for all of them
    meanwhile()
    // each put back before the sibling it was before once that sibling is back where it was, whatever order they
    // came in: put back in turn, one whose sibling was lent too and is not back yet went before a node no longer its
    // parent's, which threw, and every page of an app failed as it loaded
    var left = moved.zip(places)
    var placing = true
    while (left.nonEmpty && placing) {
      val (ready, waiting) = left.partition { case (_, (parent, next, _)) =>
        parent == null || next == null || (next.parentNode eq parent)
      }
      ready.foreach { case (el, (parent, next, hidden)) =>
        if (hidden) el.style.display = "none"
        if (parent != null) parent.insertBefore(el, next) else offPageHost.removeChild(el)
      }
      placing = ready.nonEmpty
      left = waiting
    }
    // (a sibling gone from its parent meanwhile: put back at its end)
    left.foreach { case (el, (parent, _, hidden)) =>
      if (hidden) el.style.display = "none"
      parent.appendChild(el)
    }
    boxes.map(r => (r.width / at, r.height / at))
  }

  /** `el` no longer one `reveal` hides again before the frame: it is hidden on purpose now, laid out
    * (`setLaidOutHidden`). */
  private[render] def unreveal(el: html.Element): Unit =
    if (revealed.exists(_ eq el)) revealed = revealed.filterNot(_ eq el)

  // hidden again, unless it was shown or hidden since (setVisible clears the visibility)
  private def hide(): Unit = {
    revealed.foreach { e =>
      if (e.style.visibility == "hidden") {
        e.style.display = "none"
        e.style.visibility = ""
      }
    }
    revealed = Nil
  }

  /** CSS for `everyui.Gradient`'s encoding. */
  /** A CSS radial gradient: a circle `radius` pixels about `x`, `y`, its stops from the centre out. */
  def radialGradient(x: Double, y: Double, radius: Double, stops: String): String =
    "radial-gradient(circle " + math.max(0.01, radius).toString + "px at " + x.toString + "px " + y.toString + "px, " +
      everyui.Gradient.decode(stops).map { case (hex, at) => WebFeatures.colour(hex) + " " + (at * 100.0).toString + "%" }.mkString(", ") + ")"
  def linearGradient(angle: Double, stops: String): String =
    "linear-gradient(" + angle.toString + "deg, " +
      everyui.Gradient.decode(stops).map { case (hex, at) => WebFeatures.colour(hex) + " " + (at * 100.0).toString + "%" }.mkString(", ") + ")"
  /** A CSS font-family for `family`: it, then the fallback faces (`Faces.fallbackFaces`), for what it has nothing to
    * draw with, then the system's colour emoji faces (`emojiFaces`), so an emoji anywhere draws in colour. */
  def families(family: String): String = {
    // (each family's list made once, while the fallback and emoji faces stay as they were: every text node's font
    // wrote it)
    val fallbacks = Faces.fallbackFaces()
    val emoji = Faces.colorEmojiFaces()
    if (!(fallbacks eq familiesAfter) || !(emoji eq familiesEmoji)) {
      familiesMade.clear()
      familiesAfter = fallbacks
      familiesEmoji = emoji
    }
    familiesMade.getOrElseUpdate(family,
      ("'" + family + "'" :: fallbacks.toList.map(f => "'" + f.family + "'")).mkString(", ") + ", " + emojiFaces)
  }
  private val familiesMade = scala.collection.mutable.HashMap.empty[String, String]
  private var familiesAfter: Vector[Face] = null
  private var familiesEmoji: Vector[Face] = null

  /** The systems' colour emoji faces, by name: macOS's and iOS's, Windows', Android's and Linux's, then any the app
    * registered for where a system has none (`Faces.colorEmoji`). An app that wants its own drawn before the system's
    * registers it as a fallback face (`Faces.fallback`). */
  def emojiFaces: String = systemEmoji + Faces.colorEmojiFaces().map(f => ", '" + f.family + "'").mkString
  private val systemEmoji: String = "'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji'"

  /** The system's own sans, for text with no family of the app's: `system-ui` (Chromium 56, Safari 11, Firefox 92), then
    * by name where an older engine knows no `system-ui` (webOS 3's Chromium 38, webOS 4's 53, Tizen 4's 56): Apple's,
    * Windows', Android's and ChromeOS's, then LG's as its own Enact apps name it (`LG Smart UI` from 2019's sets,
    * `LG Display` and Museo Sans before), Noto, Arial, and the engine's sans last. */
  val systemFamily: String = systemFaces + ", sans-serif"
  /** The same without the engine's sans, for a list that goes on (the emoji faces before it). */
  def systemFaces: String = "system-ui, -apple-system, 'Segoe UI', Roboto, 'LG Smart UI', 'LG Display', 'Museo Sans', " +
    "'Noto Sans', Arial"


  /** The embed keys at `el` (the page's focused element) belong to, "" for none: the name given by the nearest element
    * marked `data-everyui-embed` (an editor or other page embedded in the app; "embed" when it gives none), else
    * "field" for anything the app did not make (outside `#app`): a field, a frame, a password manager's menu. The focus
    * layer leaves such a key to it (`Platform.keyEmbed`), rather than moving the focus on an arrow or keeping Tab from it. */
  def embedOf(el: dom.Element): String =
    if (el == null || (el eq dom.document.body) || (el eq dom.document.documentElement)) ""
    else {
      val embed = WebFeatures.closest(el, "[data-everyui-embed]")
      val app = dom.document.getElementById("app")
      if (embed != null) {
        val name = embed.getAttribute("data-everyui-embed")
        if (name == null || name.isEmpty) "embed" else name
      }
      else if (app == null || !app.contains(el)) "field"
      else ""
    }

  /** Whether `el` takes typing itself: a field, a box of lines, a drop-down or an editable element. */
  def editable(el: dom.Element): Boolean = el != null && {
    val tag = el.tagName.toLowerCase
    tag == "input" || tag == "textarea" || tag == "select" || el.asInstanceOf[html.Element].isContentEditable
  }

  /** A key's name, the DOM's (`KeyboardEvent.key`); but a letter or a digit held with both Command and Option, which
    * types nothing, by its key ("c", on the person's layout: `WebKeys`) rather than the character Option makes of it on a
    * Mac ("ç"), so that a chord of Cmd+Alt and a letter (`everyui.keymap.Chord`) matches there. */
  def keyName(e: dom.KeyboardEvent): String = {
    val plain = if (e.metaKey && e.altKey) WebKeys.plain(e) else ""
    if (plain.nonEmpty) plain
    // a TV's remote by its key code (its Back is 461), where the engine's `key` is not to be relied on
    else {
      val named = WebFeatures.key(e)
      AppHosts.current.flatMap(_.keyName(e.keyCode, named)).getOrElse(named)
    }
  }

  /** Whether `e` is a key the page's focused field types or edits with (a character, Backspace, Delete, the caret's
    * keys along the line), which the browser must be left to act on whatever the app made of it: kept from the field,
    * nothing could be typed. Enter, Escape, Tab and the up and down arrows stay the app's to take. AltGr is Ctrl+Alt.
    * One held with Alt alone that ran a command is the app's all the same (`Platform.onKey`).
    * Alt and Left or Right moves no caret off a Mac (it is Back and Forward there), so it is not the field's; on a Mac
    * Option and Command with them move a word and a line, and are. Shift+Delete is the app's where it takes it (a
  * field's list of completions removing its lit row), and the field's (a cut, on Windows) where it does not. */
  def fieldKey(e: dom.KeyboardEvent): Boolean = editable(dom.document.activeElement) && {
    val key = WebFeatures.key(e)
    val character = key.codePointCount(0, key.length) == 1 && !e.metaKey && (!e.ctrlKey || e.altKey)
    val history = e.altKey && (key == "ArrowLeft" || key == "ArrowRight") && !Platform.commandKey()
    val removing = e.shiftKey && key == "Delete" && !e.ctrlKey && !e.metaKey && !e.altKey
    character || (fieldKeys.contains(key) && !history && !removing)
  }
  private val fieldKeys = Set("Backspace", "Delete", "ArrowLeft", "ArrowRight", "Home", "End")

  private var fields = Map.empty[String, Int]

  /** An id for a field that asks for `token`: the token itself for the first, then "email-2" and on, so a page with
    * two keeps them apart. */
  def fieldId(token: String): String = {
    val n = fields.getOrElse(token, 0) + 1
    fields += token -> n
    if (n == 1) token else token + "-" + n.toString
  }

  /** The page's rules for an app on a TV: no scrollbar on the page or on anything in it, by the standard rule and
    * the older Chromium's (webOS before 23), over the thin one a scroll gives itself (its own style, outranked). */
  val noScrollbars: String =
    " html, body, #app, #app * { scrollbar-width: none !important; }" +
      " ::-webkit-scrollbar { display: none !important; width: 0 !important; height: 0 !important; }"

  /** Before Chromium 62 (`WebFeatures.videoSquashes`), each box after a video, or after a box holding one (marked
    * `everyui-video-path` by `overVideo`), given a 3D transform that moves nothing, which makes it a layer of its own,
    * drawn over the picture: a 2D one does not, and the box was squashed into the layer the video shares with what is
    * over it, where a box put there later (a menu, a toast, a card of the player's) was not drawn, or drawn under the
    * picture. What the app puts on its root (`Modal`, `Toast`, `Tooltip`) comes after the box holding the screen, so
    * is reached too. A box's own transform (`setScale`) outranks it. */
  val overVideoStyle: String = " #app video ~ *, #app .everyui-video-path ~ * { transform: translateZ(0px); }"

  /** The page's rules for its fields under the browser's autofill: the words keep the field's colour (`--everyui-fill`)
    * and the box keeps its own, where the browser would paint both, and the `everyui-autofill` animation starts, so a
    * value filled without a word to the page is heard (`onValue`). */
  val autofillStyle: String =
    " @keyframes everyui-autofill { from { opacity: 1; } to { opacity: 1; } }" +
      List("autofill", "-webkit-autofill").map(s =>
        s" #app input:$s, #app textarea:$s { animation: everyui-autofill 1ms; -webkit-text-fill-color: var(--everyui-fill, currentColor);" +
          " caret-color: var(--everyui-fill, auto); transition: background-color 0s 86400s, color 0s 86400s; }").mkString

  /** The page's rules for a drop-down's open list, in the colours its select names (`setListColors`): in every browser
    * its options on the list's colour in its words (what a browser drawing its own list takes of them); where the
    * list can be drawn by the page (`appearance: base-select`, Chromium's), drawn as a menu of the theme is, raised on
    * an edge with a shadow, the option under the pointer or the keys lit, the chosen one in the accent. */
  val selectStyle: String = {
    val s = "#app select.everyui-select"
    s" $s option { background-color: var(--everyui-list); color: var(--everyui-list-text); }" +
      " @supports (appearance: base-select) {" +
      s" $s, $s::picker(select) { appearance: base-select; }" +
      // its words in the middle of its box, as the browser's own has them, and a chevron at its end that turns over
      // while it is open
      s" $s { align-items: center; }" +
      s" $s::picker-icon { content: ''; width: 0.4em; height: 0.4em; margin-inline: auto 0.2em;" +
      " border-right: 1.5px solid currentColor; border-bottom: 1.5px solid currentColor;" +
      " transform: translateY(-25%) rotate(45deg); transition: transform 0.15s; }" +
      s" $s:open::picker-icon { transform: translateY(25%) rotate(225deg); }" +
      s" $s::picker(select) { background: var(--everyui-list); color: var(--everyui-list-text);" +
      " border: 1px solid var(--everyui-list-edge); border-radius: 0.5em; padding: 0.25em; margin-block: 0.25em;" +
      // drawn above the page, out of its scale (`Platform.setUiScale`): its words scaled as the box's are
      " font-size: calc(100% * var(--everyui-ui-scale, 1));" +
      " box-shadow: 0 6px 24px rgb(0 0 0 / 45%); }" +
      s" $s option { padding: 0.375em 0.625em; border-radius: 0.375em; background-color: transparent;" +
      " outline: none; }" +
      s" $s option:hover, $s option:focus-visible { background-color: var(--everyui-list-lit); }" +
      s" $s option:checked { color: var(--everyui-list-chosen); } }"
  }

  /** A click the browser should keep: another button, or a modifier asking for a new tab or window. */
  def modified(e: dom.MouseEvent): Boolean = e.button != 0 || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey
}

/** Backend node factories. */
object Nodes {
  /** A page of the web: an `<iframe>` filling its box, allowed to play by itself, full screen and protected media, and
    * out of the page's tab order, since the keys are the app's (WebFrame). */
  /** A rich document's editing surface (everyui.rich.RichTextEditor): a box that scrolls, holding the editable
    * element (WebRichEditor). */
  def richEditor(): RenderNode = {
    val el = dom.document.createElement("div").asInstanceOf[html.Element]
    el.style.cssText = "position:absolute;left:0;top:0;margin:0;padding:0;box-sizing:border-box"
    val node = new RenderNode(el)
    node.richEditor = new WebRichEditor(el)
    node
  }

  def web(bridge: String): RenderNode = {
    val frame = dom.document.createElement("iframe").asInstanceOf[html.IFrame]
    frame.setAttribute("allow", "autoplay; encrypted-media; fullscreen")
    frame.setAttribute("allowfullscreen", "")
    frame.tabIndex = -1
    frame.style.cssText = "position:absolute;left:0;top:0;border:0;margin:0;padding:0;display:block;background:#000"
    val node = new RenderNode(frame)
    node.webFrame = new WebFrame(frame, bridge)
    node
  }

  /** An embed's box (everyui.component.Embed): a `<div>` marked `data-everyui-embed`, so the keys are the guest's while
    * the page's focus is inside it, with an id of its own for the guest to find it by, and a stacking context of its own,
    * so nothing in it is drawn over what the app puts over it. A `site`'s scripts are loaded into the page the first
    * time one of its embeds is made. */
  def embed(name: String, site: everyui.component.EmbedSite): RenderNode = {
    val node = container()
    node.el.id = WebGuests.nextId()
    node.el.setAttribute("data-everyui-embed", name)
    node.el.style.overflow = "hidden"
    // a stacking context of its own: whatever the guest raises inside it (Monaco's sticky lines and widgets, a
    // terminal's layers) stays under the menus, tooltips and dialogs the app draws over it
    node.el.style.setProperty("isolation", "isolate")
    if (site != null) {
      node.embedSite = site
      WebGuests.load(site)
    }
    node
  }

  /** The page's mount point. */
  def root(): RenderNode = {
    // the page's strict policy, where it has one, and its breaches heard, before anything is put in it (StrictPage)
    StrictPage.start()
    val existing = dom.document.getElementById("app")
    val app =
      if (existing != null) existing.asInstanceOf[html.Element]
      else {
        val created = dom.document.createElement("div").asInstanceOf[html.Element]
        created.id = "app"
        dom.document.body.appendChild(created)
        created
      }
    app.style.position = "relative"
    // The render root is a fixed VIEWPORT on every other backend — SceneGraph
    // clips to the screen and there is no document to grow. The DOM is the only
    // one that reflows, so a node animating past an edge (an elastic curve
    // overshooting to x = -3, a row travelling right) grows the page and the
    // browser shows a scrollbar. That is not just cosmetic: the scrollbar
    // narrows the layout viewport, which shifts every subsequent measurement.
    // Clip, and the DOM behaves like the other backends.
    app.style.overflow = "hidden"
    app.style.width = "100%"
    app.style.height = "100%"
    // drawn at the app's size from its top left (Platform.setUiScale), by the `scale` property, which leaves the root's
    // own `transform` (Component.scale) to it; at the window's left in a right-to-left page too, where a box narrower
    // than the page would sit at its right
    app.style.setProperty("transform-origin", "0 0")
    app.style.marginRight = "auto"
    // a link in running text shows it is one under the pointer
    PageSheet(".everyui-link:hover { text-decoration: underline; text-underline-offset: 3px; }" +
      // a scroll run from its left in every language, and what it holds in the page's direction
      " .everyui-ltr { direction: ltr; } .everyui-ltr > :not([dir]) { direction: var(--everyui-dir, ltr); }" +
      // what holds the page's focus for the app's draws no outline of the browser's: the app draws its focus, or the
      // focus layer a ring in the element's own style (`setFocusRing`), which outranks this
      " [data-everyui-held]:focus { outline: none; }" +
      RenderNode.autofillStyle + RenderNode.selectStyle +
      // on a TV (`AppHosts`) no scrollbar: a remote scrolls by the focus, and the browser's bar was drawn down Home's edge
      (if (AppHosts.current.nonEmpty) RenderNode.noScrollbars else "") +
      // before Chromium 62 each box after a video, or after a box holding one, out of a layer shared with others
      (if (WebFeatures.videoSquashes) RenderNode.overVideoStyle else ""))
    new RenderNode(app)
  }

  /** A video: an absolutely positioned `<video>`, filling its box, playing inline without controls. A browser starts
    * one with sound by itself only once the page has been used; a muted one it always starts. */
  def video(): RenderNode = media("video")

  /** Sound: an `<audio>` with nothing to draw. */
  def audio(): RenderNode = media("audio")

  private def media(tag: String): RenderNode = {
    val el = dom.document.createElement(tag).asInstanceOf[html.Element]
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.setProperty("object-fit", "cover")
    el.setAttribute("playsinline", "")
    el.setAttribute("preload", "auto")
    val node = new RenderNode(el)
    if (tag == "video" && WebFeatures.videoSquashes) node.videoPath = overVideo(el)
    node
  }

  // each box holding a video, up to the app's root, marked once it is on the page and loading, and as it is moved with
  // a source (WebMedia), so what comes after any of them is a layer of its own too (`overVideoStyle`); and unmarked as
  // its source is let go (`emptied`), or as it leaves the box, where the box holds no other video with one, so what
  // comes after it costs no layer once the picture has gone
  private def overVideo(el: html.Element): VideoPath = {
    val path = new VideoPath(el)
    List("loadstart", "playing").foreach(el.addEventListener(_, (_: dom.Event) => path.mark()))
    el.addEventListener("emptied", (_: dom.Event) => path.clear())
    path
  }

  /** A form (`everyui.form.Form`), a real `<form>` placed as a container is, so the browser and password managers see
    * its fields as one: it validates nothing itself, and holds a submit button out of sight, so Enter in a field and
    * a manager's click both send it (`onSubmit`). `kind` ("signin", "signup", ...) is kept on it for them. */
  def form(kind: String): RenderNode = {
    val el = dom.document.createElement("form").asInstanceOf[html.Element]
    el.setAttribute("novalidate", "")
    el.setAttribute("data-everyui-form", kind)
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.margin = "0px"
    val send = dom.document.createElement("button").asInstanceOf[html.Button]
    send.`type` = "submit"
    send.tabIndex = -1
    send.setAttribute("aria-hidden", "true")
    send.style.cssText = "position:absolute;left:0;top:0;width:1px;height:1px;padding:0;border:0;opacity:0;pointer-events:none"
    el.appendChild(send)
    val node = new RenderNode(el)
    node.tail = send
    node
  }

  /** A container — an absolutely positioned `<div>` other nodes are appended to. */
  def container(): RenderNode = {
    val el = dom.document.createElement("div").asInstanceOf[html.Element]
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    new RenderNode(el)
  }

  /** A drawing (everyui.draw.Drawing): a box holding an inline `<svg>` as large as it, whose paths are drawn by the
    * browser and redrawn only when they change. */
  def drawing(): RenderNode = {
    val node = container()
    val svg = dom.document.createElementNS(RenderNode.svgNs, "svg")
    svg.setAttribute("width", "100%")
    svg.setAttribute("height", "100%")
    PageSheet.attribute(svg, "position:absolute;left:0;top:0;overflow:visible;pointer-events:none")
    svg.setAttribute("stroke-linecap", "round")
    svg.setAttribute("stroke-linejoin", "round")
    node.el.appendChild(svg)
    node
  }

  /** A link — an absolutely positioned `<a>` holding other nodes. A plain click is the app's (`Link` follows it); one
    * with a modifier, another button, or on a link to a new tab is the browser's, and the app never hears of it. In an
    * app on a TV every click is the app's. */
  def link(): RenderNode = {
    val el = dom.document.createElement("a").asInstanceOf[html.Element]
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.display = "block"
    el.style.color = "inherit"
    el.style.textDecoration = "none"
    el.addEventListener("click", (e: dom.MouseEvent) => {
      // in an app on a TV (`AppHost`), every click the app's to follow (`Platform.openUrl` for another site): the page
      // never goes, nor opens a window, which there has no way back
      if (AppHosts.current.nonEmpty) e.preventDefault()
      else if (RenderNode.modified(e) || el.getAttribute("target") == "_blank") e.stopImmediatePropagation()
      else e.preventDefault()
    })
    new RenderNode(el)
  }

  /** A drop-down — a `<select>` — with no box of its own, its words in the node's own font and colour. */
  def select(): RenderNode = {
    val el = dom.document.createElement("select").asInstanceOf[html.Element]
    el.className = "everyui-select"
    // the family a text node starts with, until the app's (`Theme.family`) is set: a select drawn by the page has the
    // page's, a serif
    el.style.fontFamily = RenderNode.systemFaces + ", " + RenderNode.emojiFaces + ", sans-serif"
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.border = "none"
    el.style.outline = "none"
    el.style.padding = "0px"
    el.style.margin = "0px"
    el.style.background = "transparent"
    el.style.setProperty("box-sizing", "border-box")
    el.style.cursor = "pointer"
    new RenderNode(el)
  }

  /** A box of lines to type in — a `<textarea>` — with no box of its own. */
  def textArea(): RenderNode = {
    val el = dom.document.createElement("textarea").asInstanceOf[html.Element]
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.border = "none"
    el.style.outline = "none"
    el.style.padding = "0px"
    el.style.margin = "0px"
    el.style.background = "transparent"
    el.style.setProperty("resize", "none")
    // the family a text node starts with, until the app's (`Theme.family`) is set: a textarea's own is monospace
    el.style.fontFamily = RenderNode.systemFaces + ", " + RenderNode.emojiFaces + ", sans-serif"
    el.style.setProperty("box-sizing", "border-box")
    el.style.setProperty(WebFeatures.userSelect, "text")
    new RenderNode(el)
  }

  /** A paragraph of styled runs (`everyui.component.RichText`): a text node here, which draws them. */
  def richText(): RenderNode = text()

  /** A text node — an absolutely positioned `<div>`. */
  def text(): RenderNode = {
    val el = dom.document.createElement("div").asInstanceOf[html.Element]
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    // its starting font: the face, weight and size its own, and the rest of the shorthand (each of a font's dozen and
    // more other parts at its start) the class's, shared by every text node rather than written into each one's style
    RenderNode.textClass()
    el.className = "everyui-text"
    el.style.fontFamily = RenderNode.systemFamily
    el.style.fontWeight = "600"
    el.style.fontSize = "32px"
    el.style.color = "#1c1b1f"
    el.style.whiteSpace = "nowrap"
    new RenderNode(el)
  }

  /** A Material Icons glyph, by codepoint, `size` pixels — youi's
    * `<i class="material-icons">`. The face's ascent is its whole em, so the
    * line box is the glyph's `size` square, as youi's `line-height: 1` has it. */
  def icon(glyph: String, size: Double): RenderNode = {
    val node = text()
    node.setFont("Material Icons", 400, size)
    node.setText(glyph)
    node
  }

  /** A text field — an `<input>`, `type=password` for a secret — with no box of its own: the component draws that. */
  def input(secure: Boolean): RenderNode = {
    val el = dom.document.createElement("input").asInstanceOf[html.Input]
    el.`type` = if (secure) "password" else "text"
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.style.border = "none"
    el.style.outline = "none"
    el.style.padding = "0px"
    el.style.margin = "0px"
    el.style.background = "transparent"
    el.style.setProperty("box-sizing", "border-box")
    el.style.setProperty(WebFeatures.userSelect, "text")
    // Return on the keyboard on a touch screen (a phone's, a tablet's), as every platform has it
    // (`everyui.text.ReturnKey`, CONSUMING.md "Return in a field of one line"): the app hears it first (its action,
    // `onInputAction`, and Enter through its key hook: a TextInput's return key), and then, where the field still has
    // the page's focus and the app's key hook left Enter to the field (`RenderNode.enterTaken`: a completion chosen or
    // a row editor's commit is the app's to finish), the keyboard is put away (the field let go: `onInputDone`), unless
    // its return key says Send. Not while an input method composes words, whose Return finishes them; not on a TV's
    // browser, whose keyboard goes down by itself with the field kept (`SystemKeyboard`); and not with a keyboard of keys
    // or a mouse, whose Return leaves the field typed in
    el.addEventListener("keydown", (e: dom.KeyboardEvent) => {
      val composing = e.asInstanceOf[js.Dynamic].isComposing.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false) ||
        e.keyCode == 229
      if (WebFeatures.key(e) == "Enter" && !e.shiftKey && !composing && Nodes.touchKeyboard() &&
        everyui.text.ReturnKey.endsTyping(Option(el.getAttribute("enterkeyhint")).getOrElse("done")))
        dom.window.setTimeout(() => {
          val left = Nodes.acts(el) || !RenderNode.enterTaken
          if ((dom.document.activeElement eq el) && left) {
            // the app's doing, not the person's: the focus layer keeps the field focused (`FieldBlur`)
            FieldBlur.blurring = true
            try el.blur() finally FieldBlur.blurring = false
          }
        }, 0)
    })
    new RenderNode(el)
  }

  /** Whether a field's keyboard is the one on the screen: a touch screen with no fine pointer (a phone, a tablet with
    * no mouse or trackpad), not a TV's browser, which is driven by a remote and keeps its own keyboard's ways. */
  def touchKeyboard(): Boolean = !Platform.remoteNavigation() && Platform.touchSupport() &&
    !dom.window.matchMedia("(any-pointer: fine)").matches

  /** Whether the app hears `el`'s action (`RenderNode.onInputAction`): its Return then always puts a touch screen's
    * keyboard away after, as Android's and an iPhone's action key does, whatever the app made of Enter (NaboTV's
    * DeviceField's stop pressed again). Kept on the element, not the node, so a node costs nothing more for it. */
  def acts(el: dom.Element): Boolean =
    el.asInstanceOf[js.Dynamic].everyuiActs.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false)

  /** An image node — an `<img>`, asked for only as the browser sees it near the view (`loading="lazy"`: a card built
    * ahead of the view, or culled out of it, fetches nothing yet) and decoded off the page's thread (`decoding="async"`),
    * with its box's width and height stated as well (`setWidth`, `setHeight`). An older engine (Chromium 38) passes over
    * both and fetches at once; the box is EveryUI's, sized before the picture comes either way, so nothing moves. */
  def image(uri: String, width: Double, height: Double): RenderNode = {
    val el = dom.document.createElement("img").asInstanceOf[html.Image]
    // (before the source: set after it, a picture is already on its way)
    el.setAttribute("loading", "lazy")
    el.setAttribute("decoding", "async")
    el.src = uri
    // decoration until the app says what it shows (`ImageView.alt`): a picture with no alt at all is read out by its file name
    el.setAttribute("alt", "")
    // a drag begun on it is the app's: the browser took an `<img>`'s for its own (to carry the picture off), and the app
    // heard one move of it and never the release
    el.setAttribute("draggable", "false")
    el.style.position = "absolute"
    el.style.left = "0px"
    el.style.top = "0px"
    el.width = width.toInt
    el.height = height.toInt
    new RenderNode(el)
  }
}

/** The handful of non-render platform services the slice needs. */
object Platform {
  /** The sizes of `nodes` (`MeasuredFeature`'s batch), read with the page laid out once for them all: every one
    * hidden in the page shown for the read and every one out of it lent to it (`RenderNode.unhide`, `offPage`), all
    * written before any is read, where reading each in turn laid the page out again for each. */
  def sizesOf(nodes: List[RenderNode]): List[(Double, Double)] = {
    // read where they are (in the page, or one that cannot be moved), or lent to it
    val stays = nodes.map(n => n.onPage || !RenderNode.movable(n.el))
    nodes.zip(stays).foreach { case (n, s) => if (s && n.onPage) RenderNode.unhide(n.el) }
    // those in the page read after every one is written (shown, lent), before the lent are put back
    var staying: List[(Double, Double)] = Nil
    val lent = RenderNode.offPage(nodes.zip(stays).filterNot(_._2).map(_._1.el),
      () => staying = nodes.zip(stays).filter(_._2).map(_._1.getSize())).iterator
    val stayed = staying.iterator
    stays.map(s => if (s) stayed.next() else lent.next())
  }

  /** Whether this device can go on playing in a corner of whatever the viewer does next, and doing it. */
  /** Whether this platform has a browser engine to lend a page (Nodes.web): the browser's own, in an iframe. */
  def webViews(): Boolean = true
  /** Nothing to warm: an iframe starts with the page it shows (WebView.prewarm). */
  def prewarmWeb(): Unit = ()
  /** Whether a sound or a video of `contentType` plays `in` a WebView's page or a player: the browser's own answer
    * (`canPlayType`, "maybe" or "probably") for both, a frame's page and a `video` playing alike; and in a player an HLS
    * stream, which hls.js plays where the browser has Media Source Extensions. */
  def canPlay(contentType: String, in: everyui.media.PlayIn): Boolean = {
    import everyui.media.{MediaTypes, PlayIn}
    MediaTypes.isMedia(contentType) && {
      val element = dom.document.createElement(if (MediaTypes.isAudio(contentType)) "audio" else "video")
        .asInstanceOf[html.Media]
      element.canPlayType(contentType) != "" || (in == PlayIn.VideoView && MediaTypes.isStream(contentType) &&
        MediaTypes.bare(contentType) != "application/dash+xml" && !js.isUndefined(js.Dynamic.global.MediaSource))
    }
  }
  /** Whether a web guest runs in an embed here: in this very page. */
  def embeds(): Boolean = true
  /** Why what is behind a WebView does not show through it where its page is clear (`WebView.seenThrough`): None, as
    * an iframe is drawn clear in the page. */
  def webNotSeenThrough(): Option[String] = None
  /** Whether a WebView says where its page has gone and asks of where it goes (`WebView.followsAddress`,
    * `stopsNavigations`): a frame of another origin says neither to the page it is in. */
  def webFollowsAddress(): Boolean = false
  def webStopsNavigations(): Boolean = false
  /** Why a WebView's page has no profile of its own here (`WebView.whyNotFresh`). */
  def webNotFresh(): Option[String] = Some("a frame has the browser's own cookies and storage")
  /** The same of an embed's guest (`Embed.seenThrough`): None, its guest running in this very page. */
  def embedNotSeenThrough(): Option[String] = None

  def corners(): Boolean = false

  def toCorner(): Boolean = false

  /** What to do when the app is at the front again after being away: the page shown again, or brought back from the
    * back/forward cache. Not as it is first loaded, which is a launch. */
  def onResume(f: () => Unit): () => Unit = {
    resumers = resumers :+ f
    () => resumers = resumers.filterNot(_ eq f)
  }

  def resumed(): Unit = resumers.foreach(f => f())

  private var resumers: List[() => Unit] = Nil

  /** What to do when the app goes away from the front: another app has the screen, or the device is going to sleep.
    * A player wants to know, because nobody is watching it now. Returns what stops it being told. */
  def onAway(f: () => Unit): () => Unit = {
    aways = aways :+ f
    () => aways = aways.filterNot(_ eq f)
  }

  /** Said by the platform when it happens. */
  def away(): Unit = aways.foreach(f => f())

  private var aways: List[() => Unit] = Nil

  /** `f` told as the platform says memory is short, after EveryUI's own caches are let go
    * (`everyui.perf.MemoryPressures`). A browser has no event for it: where it says how much of its script heap is in use
    * (`performance.memory`, Chromium's), that is read every `memoryEveryMs` while the page is in sight, once something
    * listens, past 85% of the most it may grow to a moderate pressure and past 95% a critical one; elsewhere (Firefox,
    * Safari) it is never told. Returns what stops it being told. */
  def onMemoryPressure(f: everyui.MemoryPressure => Unit): () => Unit = {
    watchMemory()
    everyui.perf.MemoryPressures.listen(f)
  }

  /** How often, in ms, the page's script heap is read for memory pressure. */
  var memoryEveryMs: Double = 10000.0

  private var memoryWatched = false

  // the script heap read every `memoryEveryMs` while the page is in sight, where the browser says it
  private def watchMemory(): Unit = if (!memoryWatched) {
    memoryWatched = true
    if (!js.isUndefined(dom.window.performance.asInstanceOf[js.Dynamic].memory)) {
      def look(): Unit = {
        if (dom.document.visibilityState == "visible") {
          val pct = memoryUsedPct()
          if (pct >= 95) everyui.perf.MemoryPressures.press(everyui.MemoryPressure.Critical)
          else if (pct >= 85) everyui.perf.MemoryPressures.press(everyui.MemoryPressure.Moderate)
        }
        dom.window.setTimeout(() => look(), math.max(1000.0, memoryEveryMs))
        ()
      }
      dom.window.setTimeout(() => look(), math.max(1000.0, memoryEveryMs))
      ()
    }
  }

  /** The app asks before it is left while `guard` answers true, or any other guard does: here the browser asks with its
    * own "Leave site?" as the page is closed, reloaded or sent to another address (PageLeave), in its own words and
    * only once the person has clicked or typed on the page; a move within the app (`pushPath`) is never asked. What
    * removes it.
    *
    * {{{
    *   val unguard = Platform.leaveGuard(() => signedIn())
    *   Platform.leaveGuardWhile(editor.dirty)
    * }}} */
  def leaveGuard(guard: () => Boolean): () => Unit = {
    PageLeave.follow
    everyui.app.LeaveGuards.add(guard)
  }
  /** Guarded while `flag` is set, and the page's listener standing only while some guard might answer true. */
  def leaveGuardWhile(flag: reactify.Val[Boolean]): () => Unit = {
    PageLeave.follow
    everyui.app.LeaveGuards.addWhile(flag)
  }
  /** Leave the app as Back from its first screen does: an app on a TV leaves the way the TV has (its launcher, or its exit
    * prompt), as an untaken Back does there, with no guard asked. A page has nowhere to go, so nothing, and false.
    * (0.1.119) */
  def leaveApp(): Boolean = AppHosts.current.exists { host =>
    host.exit()
    true
  }

  // a page hidden is one nobody is watching — another tab, the window minimised, a television's own home screen
  // over the app on webOS and Tizen, the page left for another — and shown again, or brought back from the
  // back/forward cache, is somebody back; told once each way (Presence). Never its focus: devtools or another window
  // in front leaves the page in sight
  private val presence = new everyui.app.Presence(() => away(), () => resumed())
  dom.document.addEventListener("visibilitychange", (_: dom.Event) =>
    if (dom.document.visibilityState == "hidden") presence.hidden() else presence.shown())
  dom.window.addEventListener("pagehide", (_: dom.Event) => presence.hidden())
  dom.window.addEventListener("pageshow", (e: dom.PageTransitionEvent) => if (e.persisted) presence.shown())
  // and where the host says more: webOS before 6 leaves the page shown under its launcher
  AppHosts.current.foreach(_.hearPresence(() => presence.hidden(), () => presence.shown()))

  // the window's own focus, which a page in sight may still not have: another window in front of it, a popup it
  // opened. Focus gone into one of the page's own frames is the page's still (`document.hasFocus`), so a click into a
  // web view is not the window left
  private var windowHasFocus: Boolean = dom.document.hasFocus()
  dom.window.addEventListener("focus", (_: dom.Event) => if (!windowHasFocus) {
    windowHasFocus = true
    focusers.foreach(f => f())
  })
  dom.window.addEventListener("blur", (_: dom.Event) => dom.window.setTimeout(() =>
    if (windowHasFocus && !dom.document.hasFocus()) {
      windowHasFocus = false
      blurrers.foreach(f => f())
    }, 0))
  private var focusers: List[() => Unit] = Nil
  private var blurrers: List[() => Unit] = Nil

  /** What to do as the app's window gets the focus back: the person back from another window in front of it (a popup
    * the app opened to connect an account). Not as it is first loaded. On a phone or a television it is the same as
    * `onResume`. What stops it being told. */
  def onFocus(f: () => Unit): () => Unit = {
    focusers = focusers :+ f
    () => focusers = focusers.filterNot(_ eq f)
  }

  /** What to do as the app's window loses the focus to another, though it may still be in sight. */
  def onBlur(f: () => Unit): () => Unit = {
    blurrers = blurrers :+ f
    () => blurrers = blurrers.filterNot(_ eq f)
  }

  /** Whether the app's window has the focus now (`document.hasFocus`): a browser writes to the clipboard only for a
    * page that has it. */
  def windowFocused(): Boolean = dom.document.hasFocus()

  // the network's coming and going, as the browser says it: offline is sure, online only that there is a network
  private val onlineNow = reactify.Var[Boolean](dom.window.navigator.onLine)
  dom.window.addEventListener("online", (_: dom.Event) => onlineNow @= true)
  dom.window.addEventListener("offline", (_: dom.Event) => onlineNow @= false)

  /** Whether the device has a network: false is sure (none at all), true only that there is one, not that the server
    * answers. Changes as it comes and goes, so a socket can reconnect the moment it is back rather than at its next
    * try. */
  def online: reactify.Val[Boolean] = onlineNow

  // the page going for good, or into the back/forward cache, from which it may come back (onResume)
  dom.window.addEventListener("pagehide", (_: dom.Event) => closers.foreach(f => f()))
  private var closers: List[() => Unit] = Nil

  /** What to do as the app's window is closed or left: the tab closed, the page reloaded or sent elsewhere. Only what
    * can be done at once, then and there (a mark cleared, a beacon sent): nothing after it is sure to run. A page a
    * browser keeps to go back to may come back from it (`onResume`). What stops it being told. */
  def onClose(f: () => Unit): () => Unit = {
    closers = closers :+ f
    () => closers = closers.filterNot(_ eq f)
  }

  // the theme's colour scheme declared on the page (Theme.colorScheme), followed as it changes, unless the app says
  // not: the browser's own scrollbars, controls and selection follow it, and it draws a frame of the same scheme clear
  // over it rather than on an opaque canvas of its own
  private var declaresScheme = true
  everyui.theme.Theme.colorScheme.attach(_ => declareScheme())
  declareScheme()

  /** The screen's safe area: none here (a browser keeps a page inside its own; a window, a television, have none). */
  def safeArea(): everyui.layout.Insets = everyui.layout.Insets.none
  /** The whole window, where it reaches past the screen the app is laid out in, behind a phone's bars: nowhere here. */
  def windowBox(): Option[everyui.spatial.Rect] = None

  /** What the window shows outside the screen the app is laid out in (a phone's bars, round a cutout), as a dialog's
    * sheet covers the screen: `hex`, or the theme's background for "". Nothing lies outside it here. */
  def setEdges(hex: String): Unit = ()
  /** Whether the page declares the theme's colour scheme (`color-scheme` on its root and in a `<meta>`), as it does
    * unless this turns it off: an app that declares its own. */
  def declareColorScheme(on: Boolean): Unit = {
    declaresScheme = on
    if (on) declareScheme()
    else {
      dom.document.documentElement.asInstanceOf[html.Element].style.removeProperty("color-scheme")
      Option(dom.document.querySelector("meta[name=color-scheme][data-everyui]"))
        .foreach(m => m.parentNode.removeChild(m))
    }
  }

  private def declareScheme(): Unit = if (declaresScheme) {
    val scheme = everyui.theme.Theme.colorScheme()
    dom.document.documentElement.asInstanceOf[html.Element].style.setProperty("color-scheme", scheme)
    val meta = Option(dom.document.querySelector("meta[name=color-scheme]")).getOrElse {
      val made = dom.document.createElement("meta")
      made.setAttribute("name", "color-scheme")
      made.setAttribute("data-everyui", "")
      dom.document.head.appendChild(made)
      made
    }
    meta.setAttribute("content", scheme)
  }

  // a reload into a new build named its address afresh (`reload`): the address goes back to what it was
  private val reloadParam = "_b"
  locally {
    val search = dom.window.location.search
    if (search.contains(reloadParam + "=")) {
      val kept = search.stripPrefix("?").split("&").filterNot(_.startsWith(reloadParam + "=")).mkString("&")
      dom.window.history.replaceState(dom.window.history.state, "",
        dom.window.location.pathname + (if (kept.isEmpty) "" else "?" + kept) + dom.window.location.hash)
    }
  }

  def log(message: String): Unit = dom.console.log("[ui] " + message)

  /** A failure with its cause: the console gets the stack. */
  def logError(message: String, t: Throwable): Unit = {
    dom.console.log("[ui] ERROR " + message + ": " + t.toString)
    dom.console.error(t.asInstanceOf[js.Any])
  }

  def ticks(): Double = dom.window.performance.now()

  /** Served next to index.html (under a sealed bundle's base: WebAssets). */
  def imagePath(name: String): String = WebAssets.url("images/" + name)

  // The window's inner size, as youi's `ui` measures it. The root clips its
  // content, so no scrollbar ever takes space out of it.
  /** Web, or the host the app is packaged for (`AppHosts`: a TV's web runtime, `WebOS`). */
  def kind: PlatformKind = AppHosts.current.fold(PlatformKind.Web)(_.kind)
  /** A TV browser (webOS, Tizen, a set-top box) is driven by a remote; anything else by a pointer, touch, or both. */
  def remoteNavigation(): Boolean = AppHosts.current.nonEmpty || {
    val agent = dom.window.navigator.userAgent
    agent.contains("Web0S") || agent.contains("Tizen") || agent.contains("SmartTV") || agent.contains("SMART-TV") || agent.contains("Roku")
  }
  /** The TV's system version as its maker names it (webOS "6", "22", "25": `WebOSFacts.version`); "" in a browser,
    * whose system the page is not told reliably. */
  def osVersion(): String = AppHosts.current.fold("")(_.osVersion)
  def touchSupport(): Boolean = {
    val points = dom.window.navigator.asInstanceOf[js.Dynamic].maxTouchPoints
    !js.isUndefined(points) && points.asInstanceOf[Int] > 0
  }
  def pointerSupport(): Boolean = !remoteNavigation() && dom.window.matchMedia("(pointer: fine)").matches
  def keyboardSupport(): Boolean = !remoteNavigation()

  /** The DOM scrolls a scrollable node itself. */
  def nativeScroll(): Boolean = true
  /** `url` in a new tab; in an app on a TV (`AppHost`), the system's browser, never this window (`HostUrls`). `done` is
    * told whether it was opened: false for an address no platform opens, and on a TV one its browser does not open,
    * or where it has none or refused it (logged). */
  def openUrl(url: String, done: Boolean => Unit = _ => ()): Unit =
    HostUrls.open(url, AppHosts.current, u => { dom.window.open(u, "_blank", "noopener,noreferrer"); () }, done)
  /** Leave for `url`, in this tab; in an app on a TV, which has no way back from another site, `openUrl`. */
  def navigate(url: String): Unit =
    if (AppHosts.current.nonEmpty) openUrl(url)
    else if (everyui.component.NavigationUrl.safe(url)) dom.window.location.assign(url)
  /** What the tab is called. */
  def setTitle(title: String): Unit = dom.document.title = title
  /** A count of what is new (the unread), on the tab's icon: a red circle with the count over the page's own icon
    * ("9+" over 9), and the page's icon back as it was at 0; an installed app's badge too, where the browser has one
    * (`FaviconBadge`). The app keeps the count; this only shows it. */
  def setBadge(count: Int): Unit = FaviconBadge.set(count)
  /** Whether the person lets the app show notifications (`showNotice`): followed as they change it in the browser. */
  def notificationPermission: reactify.Val[everyui.Permission] = Notices.permission
  /** The browser's prompt for notifications. Only from a click or a key the person made (never as the page loads), or
    * the browser refuses without asking; `notificationPermission` changes with the answer. */
  def askNotificationPermission(): Unit = Notices.ask()
  /** `notice` shown as a notification, through the page's service worker where it has one, so it shows while the tab
    * is in the background; nothing while the permission is not given, or while the person is looking at the page and
    * `notice.onlyWhenHidden`. A click on it brings the app's window to the front and runs `onClick` (`Notices`). */
  def showNotice(notice: everyui.push.Notice, onClick: () => Unit): Unit = Notices.show(notice, onClick)

  /** Whether a `Backdrop` plays a video behind a screen (`videoSource`): a browser does, muted, inline and looping. */
  def backdropVideo(): Boolean = true

  /** A light tick under the finger (`everyui.event.Haptics`): none here, where a browser has only a buzz
    * (`navigator.vibrate`), too strong for it and deaf to the person's own touch setting. */
  def hapticTick(): Unit = ()

  /** Whether people ask for less motion (`everyui.motion.ReduceMotion`): the page told `prefers-reduced-motion`. */
  def reduceMotion(): Boolean = dom.window.matchMedia(lessMotion).matches
  /** The setting as it changes, which the browser says at once. */
  def watchReduceMotion(f: Boolean => Unit): Unit = {
    val query = dom.window.matchMedia(lessMotion)
    WebFeatures.changes(query)(() => f(query.matches))
  }
  private val lessMotion = "(prefers-reduced-motion: reduce)"
  /** "dark" or "light": what the person has asked the browser and the system for (`prefers-color-scheme`). */
  /** No setting for more time to read or act is read here: 1. */
  def timeScale(): Double = 1.0
  def systemColorScheme(): String = if (dom.window.matchMedia(darkScheme).matches) "dark" else "light"
  /** The scheme as the person changes it, told as the browser says it changed. */
  def watchColorScheme(f: String => Unit): Unit = {
    val query = dom.window.matchMedia(darkScheme)
    WebFeatures.changes(query)(() => f(if (query.matches) "dark" else "light"))
  }
  private val darkScheme = "(prefers-color-scheme: dark)"
  /** How large the person asked the browser to draw text: its default size (`font-size: medium`) over 16 pixels, 1 as
    * it comes. Browser zoom is not in it: the page's pixels are zoomed already. */
  def systemTextScale(): Double = {
    val probe = dom.document.createElement("div").asInstanceOf[html.Element]
    probe.style.cssText = "position:absolute;visibility:hidden;font-size:medium"
    dom.document.body.appendChild(probe)
    val px = dom.window.getComputedStyle(probe).fontSize.stripSuffix("px").toDoubleOption.getOrElse(16.0)
    dom.document.body.removeChild(probe)
    if (px > 0.0) px / 16.0 else 1.0
  }
  /** The text size as the person changes it: read again as the page comes back into sight (a browser says nothing
    * as its settings change). */
  def watchTextScale(f: Double => Unit): Unit =
    dom.document.addEventListener("visibilitychange", (_: dom.Event) =>
      if (dom.document.visibilityState == "visible") f(systemTextScale()))

  /** `words` read out by a screen reader when it next can, not cutting in on what it is reading (a new message in a
    * chat): a polite live region, made on first use, clipped to nothing at the page's corner. Not pushed off the
    * page's edge: in a right-to-left page on a phone, a region far off its left widened the page the browser lays out,
    * and everything moved off the screen. The same words again are still read. */
  def announce(words: String): Unit = speak("everyui-announce", "polite", "status", words)
  /** `words` read out by a screen reader at once, cutting in on what it is reading (an error): an assertive live
    * region beside the polite one. */
  def alert(words: String): Unit = speak("everyui-alert", "assertive", "alert", words)
  private def speak(id: String, live: String, role: String, words: String): Unit = {
    AppHosts.current.foreach(_.speak(words, cut = live == "assertive"))
    val region = Option(dom.document.getElementById(id)).getOrElse {
      val made = dom.document.createElement("div").asInstanceOf[html.Element]
      made.id = id
      made.setAttribute("aria-live", live)
      made.setAttribute("role", role)
      made.style.cssText = "position:absolute;left:0;top:0;width:1px;height:1px;margin:-1px;padding:0;border:0;" +
        "overflow:hidden;clip:rect(0 0 0 0);clip-path:inset(50%);white-space:nowrap"
      dom.document.body.appendChild(made)
      made
    }
    region.textContent = ""
    dom.window.setTimeout(() => region.textContent = words, 50.0)
  }

  /** The page's head says what the page now shown is (`everyui.seo.SEO`): its title, description, canonical
    * address, preview, other forms and structured data, replacing what the page before it said. What the server wrote
    * into the page first is replaced the same way, so the head never holds two of anything. */
  def setSEO(meta: everyui.seo.SEO): Unit = {
    val head = dom.document.head
    val written = head.querySelectorAll("[data-everyui-meta]")
    (0 until written.length).map(written(_)).foreach(e => head.removeChild(e))
    def add(tag: String, attributes: (String, String)*): Unit = {
      val e = dom.document.createElement(tag)
      attributes.foreach { case (k, v) => e.setAttribute(k, v) }
      e.setAttribute("data-everyui-meta", "")
      head.appendChild(e)
    }
    def absolute(url: String): String =
      if (url.isEmpty || url.contains("://")) url else dom.window.location.origin + (if (url.startsWith("/")) url else "/" + url)
    setTitle(meta.title)
    if (meta.description.nonEmpty) add("meta", "name" -> "description", "content" -> meta.description)
    if (meta.canonical.nonEmpty) add("link", "rel" -> "canonical", "href" -> absolute(meta.canonical))
    if (meta.noindex) add("meta", "name" -> "robots", "content" -> "noindex")
    if (meta.siteName.nonEmpty) add("meta", "property" -> "og:site_name", "content" -> meta.siteName)
    add("meta", "property" -> "og:title", "content" -> meta.title)
    if (meta.description.nonEmpty) add("meta", "property" -> "og:description", "content" -> meta.description)
    add("meta", "property" -> "og:type", "content" -> meta.kind)
    if (meta.canonical.nonEmpty) add("meta", "property" -> "og:url", "content" -> absolute(meta.canonical))
    if (meta.image.nonEmpty) add("meta", "property" -> "og:image", "content" -> absolute(meta.image))
    add("meta", "name" -> "twitter:card", "content" -> (if (meta.image.nonEmpty) "summary_large_image" else "summary"))
    meta.alternates.foreach { a =>
      add("link", "rel" -> "alternate", "type" -> a.contentType, "href" -> a.href, "title" -> a.title)
    }
    meta.jsonLd.foreach { json =>
      val script = dom.document.createElement("script")
      script.setAttribute("type", "application/ld+json")
      script.setAttribute("data-everyui-meta", "")
      script.asInstanceOf[js.Dynamic].textContent = TrustedTypes.dataBlock(json)
      head.appendChild(script)
    }
  }

  /** A component's size is read in a batch (`MeasuredFeature`): every size asked for while the script runs is read
    * together at the end of its turn, before the browser draws, so the page is laid out once for all of them rather than
    * once for each read that follows a change. Nothing is drawn in between, so nothing shows the difference. */
  def measuresInBatches: Boolean = true
  /** A line of words held to a limit is cut there with an ellipsis by the page (`text-overflow`), and wrapping words are
    * wrapped there by it (`max-width`), with nothing measured (`TextView`): measuring them, just after they were written,
    * made the browser lay the page out for each. */
  def cutsAtLimit: Boolean = true
  /** `f` once the page has been painted at least once: after the next frame the browser draws. What the server wrote
    * into the page (its content, as plain HTML) is then on the screen before the app starts building over it, and a
    * page's first and largest paints are that content's, not the app's; an app with nothing written in waits one frame.
    * A tab opened in the background draws no frames until it is shown, so a moment later it starts regardless. */
  def afterFirstPaint(f: () => Unit): Unit = {
    var started = false
    val go: js.Function0[Unit] = () => if (!started) {
      started = true
      f()
    }
    dom.window.requestAnimationFrame(_ => dom.window.setTimeout(go, 0))
    dom.window.setTimeout(go, 100)
  }

  /** `f` at the end of the script's turn, before the browser draws: a microtask. */
  def beforePaint(f: () => Unit): Unit = WebFeatures.microtask(f)

  /** The first screen is drawn: what the server wrote into the page to stand in for it until then (the page's content
    * as plain HTML, for whatever reads the page without running it) goes. */
  def drawn(): Unit = {
    val snapshot = dom.document.getElementById("everyui-snapshot")
    if (snapshot != null && snapshot.parentNode != null) snapshot.parentNode.removeChild(snapshot)
  }
  /** The browser names itself (and sends the page as the referrer), as a tile server asks. */
  def identify(app: String): Unit = ()
  /** `text` onto the clipboard: the async clipboard where the page is a secure context, else the selection command. */
  /** Every colour on the page scaled, channel by channel (1 each leaves it as it is): an SVG colour matrix the page's
    * root is filtered through, or no filter. */
  def tint(red: Double, green: Double, blue: Double): Boolean = {
    val app = dom.document.getElementById("app").asInstanceOf[html.Element]
    if (app != null) {
      if (red >= 0.999 && green >= 0.999 && blue >= 0.999) app.style.removeProperty(WebFeatures.filter)
      else {
        var svg = dom.document.getElementById("everyui-tint")
        if (svg == null) {
          svg = dom.document.createElementNS("http://www.w3.org/2000/svg", "svg")
          svg.setAttribute("id", "everyui-tint")
          svg.setAttribute("width", "0")
          svg.setAttribute("height", "0")
          PageSheet.attribute(svg, "position:absolute")
          dom.document.body.appendChild(svg)
        }
        // (EveryUI's own markup, numbers alone: a Trusted Type of its policy where the page is strict)
        svg.asInstanceOf[js.Dynamic].innerHTML = TrustedTypes.html(
          "<filter id=\"everyui-tint-matrix\" color-interpolation-filters=\"sRGB\"><feColorMatrix " +
          "type=\"matrix\" values=\"" + red.toString + " 0 0 0 0 0 " + green.toString + " 0 0 0 0 0 " + blue.toString +
          " 0 0 0 0 0 1 0\"/></filter>")
        app.style.setProperty(WebFeatures.filter, "url(#everyui-tint-matrix)")
      }
    }
    true
  }

  /** The screen kept on through the browser's wake lock, where it has one (and the page is showing), or let sleep. */
  def keepAwake(on: Boolean): Unit = {
    val wakeLock = dom.window.navigator.asInstanceOf[js.Dynamic].wakeLock
    if (on && wakeSentinel.isEmpty && !js.isUndefined(wakeLock))
      wakeLock.request("screen").asInstanceOf[js.Promise[js.Dynamic]].`then`[Unit](s => wakeSentinel = Some(s))
    else if (!on) {
      wakeSentinel.foreach(_.release())
      wakeSentinel = None
    }
  }
  private var wakeSentinel: Option[js.Dynamic] = None

  /** Whether copyText reaches a clipboard: it does. */
  def clipboard(): Boolean = true
  /** Whether people select text with the pointer (`Component.selectable`): not on a television's browser. */
  def selectsText(): Boolean = !remoteNavigation()
  /** The words selected on the page, or "". */
  def selectedText(): String = Option(dom.window.getSelection()).map(_.toString).getOrElse("")
  /** The words selected as clean HTML and plain prose, where they lie in views that say how they copy
    * (`Component.copyAs`, `RichCopy`). */
  def selectedRich(): Option[(String, String)] = RichCopy.selection()
  /** `html` and `text` on the clipboard together (`RichCopy.write`). */
  def copyRich(html: String, text: String): Unit = RichCopy.write(html, text)
  def copyText(text: String): Unit = {
    val clipboard = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
    if (!js.isUndefined(clipboard)) clipboard.writeText(text)
    else execCopy(text)
  }
  /** `text` on the clipboard, then `done` told whether the browser wrote it: `navigator.clipboard.writeText`'s promise,
    * and where there is no such API, or it refuses (a window without the focus, a permission not given), the older
    * `execCommand` copy's answer. */
  def copyThen(text: String, done: Boolean => Unit): Unit = {
    val clipboard = dom.window.navigator.asInstanceOf[js.Dynamic].clipboard
    if (js.isUndefined(clipboard)) done(execCopy(text))
    else {
      val wrote: js.Function1[js.Any, Unit] = _ => done(true)
      val refused: js.Function1[js.Any, Unit] = _ => done(execCopy(text))
      val written = try Some(clipboard.writeText(text)) catch { case _: Throwable => None }
      written.fold(refused(js.undefined))(_.`then`(wrote, refused))
    }
  }
  // the copy of a browser without `navigator.clipboard`: a selected text area copied, and whether it was
  private def execCopy(text: String): Boolean = {
    val area = dom.document.createElement("textarea").asInstanceOf[html.TextArea]
    area.value = text
    dom.document.body.appendChild(area)
    area.select()
    val copied = try dom.document.execCommand("copy") catch { case _: Throwable => false }
    dom.document.body.removeChild(area)
    copied
  }

  /** The page's path and query (`/runs?state=x`) — what a screen is reached at. */
  /** On a TV, which has no address bar and whose Back is the app's, the path is the app's own, starting at "/". */
  def path(): String = tvPath.getOrElse(dom.window.location.pathname + dom.window.location.search)
  /** Show `path` in the address bar as a new history entry, without loading anything. */
  def pushPath(path: String): Unit =
    if (tvPath.nonEmpty) tvPath = Some(path) else BrowserSteps.push(path)
  /** The path after the browser's back or forward: never on a TV, whose screens go back by themselves. */
  def onPath(f: String => Unit): Unit =
    if (tvPath.isEmpty) dom.window.addEventListener("popstate", (_: dom.Event) => f(path()))
  private var tvPath: Option[String] = AppHosts.current.map(_.startPath)

  /** Run `f` after the current event: one thread, but the same order as every other backend. */
  /** Back is the browser's own, so the address bar and its back button stay in step (the screen manager hears the
    * new path). */
  def historyBack(): Boolean = tvPath.isEmpty && {
    dom.window.history.back()
    true
  }

  /** Show `path` in the address bar in place of the entry showing, without a new one and without loading anything:
    * what an address used once becomes (`/join/<token>` as `/join`), so the token is not left in the history. */
  def replacePath(path: String): Unit =
    if (tvPath.nonEmpty) tvPath = Some(path) else dom.window.history.replaceState(dom.window.history.state, "", path)

  /** Nothing: the history is the browser's, and a page cannot take an entry out of it. What must not be gone back to is
    * written over as it is left (`replacePath`). A TV's app keeps no paths. (0.1.119) */
  def clearPaths(): Unit = ()

  /** Forward is the browser's own, as back is. */
  def historyForward(): Boolean = tvPath.isEmpty && {
    dom.window.history.forward()
    true
  }

  /** Whether the browser's history has an entry of the app's to go back to, or forward to again (`BrowserSteps`): for
    * an app's own Back and Forward buttons. Never on a TV, whose screens go back by themselves. */
  def canGoBack: reactify.Val[Boolean] = {
    if (tvPath.isEmpty) BrowserSteps.begin()
    BrowserSteps.back
  }
  def canGoForward: reactify.Val[Boolean] = {
    if (tvPath.isEmpty) BrowserSteps.begin()
    BrowserSteps.forward
  }
  /** The browser's own Back and Forward, where its history has a step that way (the app hears the path it arrives at,
    * `onPath`): whether there was one. Alt+Left, a mouse's side buttons and the browser's buttons are the browser's. */
  def back(): Boolean = tvPath.isEmpty && canGoBack() && historyBack()
  def forward(): Boolean = tvPath.isEmpty && canGoForward() && historyForward()

  /** A value kept for this window alone, across a reload of it (`sessionStorage`): each of two windows of the app its
    * own, and gone with the window. "" when there is none, or the browser keeps nothing. */
  def windowSetting(name: String): String =
    try Option(dom.window.sessionStorage.getItem(name)).getOrElse("") catch { case _: Throwable => "" }

  /** Keep `value` under `name` for this window; "" forgets it. */
  def saveWindowSetting(name: String, value: String): Unit =
    try {
      if (value.isEmpty) dom.window.sessionStorage.removeItem(name) else dom.window.sessionStorage.setItem(name, value)
    }
    catch { case _: Throwable => () }

  /** Whether a rich document is edited in place here (everyui.rich.RichTextEditor): it is, in an editable element. */
  def richEditing(): Boolean = true

  /** A new window of this app at `path` (in the app: `/w/3`, never another site), the size of this one and just
    * below and to the right of it. False where it was not opened: refused by the browser (best from a click or a key),
    * or a path that is not the app's; never in an app on a TV (`AppHost`), which has the one window. */
  def openWindow(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Boolean =
    if (!path.startsWith("/") || path.startsWith("//")) false
    else if (AppHosts.current.nonEmpty) false
    else {
      val w = dom.window
      val features = "popup,width=" + w.outerWidth.toString + ",height=" + w.outerHeight.toString + ",left=" +
        (w.screenX + 32).toString + ",top=" + (w.screenY + 32).toString
      val opened = w.open(path, "_blank", features)
      opened != null && !js.isUndefined(opened)
    }

  /** A window for an address the app does not have yet, reserved now, in the person's press, where a browser opens
    * nothing after it (an OAuth address the server answers with): blank until `go`, closed by `cancel`. Kept apart
    * from the app (no `opener`) before it goes anywhere, showing `waiting` (its title and words) until then. Where the
    * browser would not open one, the target says so (`held` false), and `go` opens the address as `openUrl` does,
    * which it will likely refuse in turn: offer a link to press instead. An app on a TV (`AppHost`) holds no window:
    * `go` is `openUrl`, its browser. */
  def openUrlLater(waiting: String = ""): everyui.app.UrlTarget = {
    val held = if (AppHosts.current.nonEmpty) null else dom.window.open("", "_blank")
    if (held == null || js.isUndefined(held)) new everyui.app.UrlTarget(url => openUrl(url), () => (), held = false)
    else {
      if (waiting.nonEmpty) try {
        val page = held.document
        page.title = waiting
        val words = page.createElement("p")
        words.textContent = waiting
        PageSheet.attribute(words, "font: 16px " + RenderNode.systemFamily + "; margin: 3em; text-align: center; color: #555")
        page.body.appendChild(words)
      }
      catch { case _: Throwable => () }
      held.asInstanceOf[js.Dynamic].opener = null
      new everyui.app.UrlTarget(url =>
        if (everyui.component.NavigationUrl.safe(url)) held.location.href = url else held.close(),
        () => held.close())
    }
  }

  /** Which build of the app this page loaded: the version its script was loaded by (`main.js?v=…`, or the WebAssembly
    * loader's, which `everyuiWebScripts` writes from what it holds), "" where it was loaded by none. A server serving a
    * newer one answers with another, and the page can `reload` into it. */
  def buildId(): String = {
    val scripts = dom.document.querySelectorAll("script[src]")
    val version = """[?&]v=([^&#]+)""".r
    (0 until scripts.length).map(i => Option(scripts(i).getAttribute("src")).getOrElse("")).collectFirst {
      case src if src.contains("main.js?") || src.contains("everyui-loader.js?") => version.findFirstMatchIn(src)
    }.flatten.map(_.group(1)).getOrElse("")
  }

  /** The page loaded again, its address named afresh so no cache can answer it with the build it has (the address
    * goes back to what it was as it loads). True: a page can always be. */
  def reload(): Boolean = {
    val url = new dom.URL(dom.window.location.href)
    url.searchParams.set(reloadParam, js.Date.now().toLong.toString)
    dom.window.location.replace(url.href)
    true
  }

  /** The device's time zone, as IANA names it ("America/Chicago"); "UTC" where the browser does not say. */
  def timeZone(): String =
    try {
      val zone = js.Dynamic.newInstance(js.Dynamic.global.Intl.DateTimeFormat)().resolvedOptions().timeZone
      if (js.isUndefined(zone) || zone == null) "UTC" else zone.toString
    }
    catch { case _: Throwable => "UTC" }

  /** `f` told as the time zone changes (everyui.date.TimeZones). What stops it being told. */
  def onTimeZone(f: () => Unit): () => Unit = everyui.date.TimeZones.onChange(f)

  /** A moment marked (everyui.perf.Marks) where a check can read it: `window.everyuiMarks`, `{name, at}` each, the
    * last 200. */
  def marked(name: String, at: Double): Unit = {
    val window = dom.window.asInstanceOf[js.Dynamic]
    if (js.isUndefined(window.everyuiMarks)) window.everyuiMarks = js.Array[js.Any]()
    val marks = window.everyuiMarks.asInstanceOf[js.Array[js.Any]]
    marks.push(js.Dynamic.literal(name = name, at = at))
    if (marks.length > everyui.perf.Marks.kept) marks.shift()
  }

  /** A check a harness reads (`everyui.access.Access.expose`): `window.<name>()`, answering what `f` says now, read
    * as JSON into objects where `json`. */
  def expose(name: String, f: () => String, json: Boolean): Unit = {
    val read: js.Function0[js.Any] = () => if (json) js.JSON.parse(f()) else f()
    dom.window.asInstanceOf[js.Dynamic].updateDynamic(name)(read)
  }

  /** An ARB file's messages (everyui.i18n.Arb). */
  def parseMessages(arb: String): Map[String, String] = everyui.i18n.Arb.parse(arb)

  /** A text file served with the page (a translation, an SVG icon), or at another origin that allows the page to read
    * it (CORS); "" if it cannot be had. */
  def readText(path: String, done: String => Unit): Unit = {
    val text: js.Function1[js.Dynamic, js.Any] = r => if (r.ok.asInstanceOf[Boolean]) r.text() else ""
    val ok: js.Function1[js.Any, Unit] = t => done(t.toString)
    val failed: js.Function1[js.Any, Unit] = _ => done("")
    WebFetch(path).applyDynamic("then")(text).applyDynamic("then")(ok, failed)
  }

  /** The character at a Unicode code point, as a string. */
  def fromCodePoint(codePoint: Int): String = new String(Character.toChars(codePoint))

  /** The browser's language, as a BCP 47 tag (`en-US`). */
  def language(): String = dom.window.navigator.language

  /** The page's reading direction: text, fields and alignment follow it. */
  def setDirection(rtl: Boolean): Unit = {
    val dir = if (rtl) "rtl" else "ltr"
    dom.document.documentElement.setAttribute("dir", dir)
    // for what a scroll run from its left in every language holds (.everyui-ltr)
    dom.document.documentElement.asInstanceOf[html.Element].style.setProperty("--everyui-dir", dir)
    // (written in, where there are no custom properties: Chromium 49)
    if (!WebFeatures.customProperties) {
      var rule = dom.document.getElementById("everyui-dir")
      if (rule == null) {
        rule = dom.document.createElement("style")
        rule.id = "everyui-dir"
        dom.document.head.appendChild(rule)
      }
      rule.textContent = ".everyui-ltr > :not([dir]) { direction: " + dir + "; }"
    }
  }
  /** The page's language (`zh-Hant`), which the browser chooses CJK faces by. */
  def setLanguage(code: String): Unit = dom.document.documentElement.setAttribute("lang", code.replace("_", "-"))

  /** A page has one thread: the work is done at once, and what it hands back by `later` comes on a turn after. A throw
    * out of it is caught and told (`Errors.onCallbackThrow`, as "Platform.offThread"), as on the other platforms. */
  def offThread(f: () => Unit): Unit = everyui.error.Errors.callback("Platform.offThread", f)

  /** Whether this is the thread that draws: the only one there is here. */
  def onDrawingThread(): Boolean = true
  /** Whether `node` is read on the thread that draws rather than here: never, this being it. */
  def readsLater(node: RenderNode): Boolean = false

  def later(f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.later()
    dom.window.setTimeout(() => everyui.error.Errors.callback("Platform.later", f), 0)
  }
  /** `f` once what is running now is done, before the browser draws (a microtask): what follows from it is drawn in
    * the same frame, where `later` can come after a frame drawn in between. */
  def afterTurn(f: () => Unit): Unit = beforePaint(f)
  /** `f` once `seconds` have passed. */
  def after(seconds: Double, f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.after(seconds)
    dom.window.setTimeout(() => everyui.error.Errors.callback("Platform.after", f), seconds * 1000.0)
  }

  /** A value kept across visits (`localStorage`), or "" when there is none. */
  def setting(name: String): String = {
    val v = dom.window.localStorage.getItem(name)
    if (v == null) "" else v
  }
  /** Keep `value` under `name`; "" forgets it. */
  // nowhere safer than the settings to keep a secret here
  def secret(name: String): String = setting(name)
  def saveSecret(name: String, value: String): Unit = saveSetting(name, value)
  /** The secret kept under `name`, told to `got` at once: reading one here holds nothing up. */
  def secretThen(name: String, got: String => Unit): Unit = got(secret(name))

  def saveSetting(name: String, value: String): Unit =
    if (value.isEmpty) dom.window.localStorage.removeItem(name) else dom.window.localStorage.setItem(name, value)
  /** Keep `value` under `name` before this returns ("" forgets it): `localStorage` is written as it is set, as
    * `saveSetting` writes it, the browser keeping it as durably as a page can. Whether it was kept: false where the
    * browser refused it (its storage full, or none to the page). */
  def saveSettingNow(name: String, value: String): Boolean =
    try {
      saveSetting(name, value)
      true
    } catch { case t: Throwable => log("The setting " + name + " was not written: " + WebErrors.message(t)); false }

  /** The device's own store of documents (see [[everyui.store.Store]]).
    *
    * `localStorage` for now, which is the reason the surface above is written in callbacks rather than returns:
    * this is the backend that will not stay synchronous. A browser gives `localStorage` a few megabytes and hands
    * it over as strings, which is enough to cache a screen but not a library — IndexedDB is where this goes (via
    * LightDB, which speaks it), and the callback is already shaped to answer later when it does. Nothing above
    * changes when it moves; only these five bodies.
    *
    * A browser may refuse the storage outright (a private window, or site data blocked): reaching for it throws,
    * and then nothing is kept and every read comes back empty, which each caller already draws a screen from. */
  private def storeKey(space: String, key: String): String = "everyui-store:" + space + ":" + key

  private def storage[T](refused: T)(f: dom.Storage => T): T =
    try f(dom.window.localStorage) catch { case _: Throwable => refused }

  def storeGet(space: String, key: String, got: Option[String] => Unit): Unit = got(storage[Option[String]](None) { s =>
    val value = s.getItem(storeKey(space, key))
    if (value == null || value.isEmpty) None else Some(value)
  })

  def storePut(space: String, key: String, value: String, done: () => Unit): Unit = {
    // a browser refuses a write once its quota is met, and a cache that cannot be written is still a working app
    storage(())(_.setItem(storeKey(space, key), value))
    done()
  }

  def storeDelete(space: String, key: String, done: () => Unit): Unit = {
    storage(())(_.removeItem(storeKey(space, key)))
    done()
  }

  def storeKeys(space: String, got: List[String] => Unit): Unit = got(storage[List[String]](Nil) { s =>
    val prefix = storeKey(space, "")
    var found: List[String] = Nil
    var i = 0
    while (i < s.length) {
      val name = s.key(i)
      if (name != null && name.startsWith(prefix)) found = name.substring(prefix.length) :: found
      i += 1
    }
    found
  })

  def storeClear(space: String, done: () => Unit): Unit = {
    storeKeys(space, keys => storage(())(s => keys.foreach(k => s.removeItem(storeKey(space, k)))))
    done()
  }

  /** The browser and the system it runs on, as its user agent says them. */
  /** What it is, as its maker names it; the same as its name where the platform knows no more than that. */
  def deviceModel(): String = deviceName()

  /** Whether the app can open another app here (`Apps.launches`, the same answer): an LG TV's Application Manager, where
    * its Luna bus answers (WebOSTv); a browser opens none. It was false everywhere on the web, so an app that asked it on
    * an LG TV handed a title to another device where the TV could have opened its app. */
  def launchesApps(): Boolean = AppsAccess.launches()
  /** Whether the browser plays `codec`, by a media server's name for it ("vp9", "hevc", "aac") or a whole MIME type
    * with its codecs (WebCodecs). */
  def decodes(codec: String): Boolean = WebCodecs.plays(codec)
  /** Whether the browser plays `codec` in `container` ("mp4", "webm", "mkv", "ts", "hls"; "" for any), at
    * `profile`, `level` and `bitDepth` ("" or 0 for any), asked as the MIME type with its codecs that says them
    * all (WebCodecs). */
  def decodes(codec: String, container: String, profile: String = "", level: String = "", bitDepth: Int = 0): Boolean =
    WebCodecs.plays(everyui.component.MediaFormat.of(codec, container, profile, level, bitDepth))
  // an app here is updated by whatever put it here, never by itself
  def canInstallApps(): Boolean = false
  def openInstallSettings(): Unit = ()
  def installApp(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit =
    done(Some("Updates install only on Android"))
  /** Which of the site's own apps are installed on this device, as Chrome on Android says (RelatedAppsAccess): those the
    * web manifest names in `related_applications` whose app names the site back, both written from the build's
    * `AppDomains`. None where the browser cannot say. An empty list is no proof that there is none: Chrome answers it in
    * a private window too, and for an app that does not name the site. */
  def relatedApps(): everyui.async.Task[Option[List[everyui.RelatedApp]]] = RelatedAppsAccess.installed()
  /** The hardware facts a performance report is read with: none this platform will say. */
  def deviceProfile(): List[(String, String)] = Nil

  /** What the browser says of the device at launch (`everyui.perf.Perf.device`): its memory, rounded by the browser to a
    * few sizes (`navigator.deviceMemory`, Chrome's), and its cores, where it says them. */
  def deviceHint(): everyui.perf.DeviceHint = {
    val navigator = dom.window.navigator.asInstanceOf[js.Dynamic]
    val memory = navigator.deviceMemory.asInstanceOf[js.UndefOr[Double]].toOption
    val cores = navigator.hardwareConcurrency.asInstanceOf[js.UndefOr[Double]].toOption
    val model = deviceModel()
    everyui.perf.DeviceHint(
      model = if (model.isEmpty) None else Some(model),
      ramMb = memory.map(gb => (gb * 1024.0).toInt),
      cores = cores.map(_.toInt),
      lowPower = Some(TvEngine.slow(remoteNavigation(), dom.window.navigator.userAgent)))
  }
  /** A browser says nothing of the device's memory running low. */
  def memoryLevel(): String = ""
  /** The share of the page's script heap in use, where the browser says (`performance.memory`, Chrome's), or -1. */
  def memoryUsedPct(): Int = {
    val memory = dom.window.performance.asInstanceOf[js.Dynamic].memory
    if (js.isUndefined(memory)) -1
    else {
      val limit = memory.jsHeapSizeLimit.asInstanceOf[Double]
      if (limit <= 0.0) -1 else (memory.usedJSHeapSize.asInstanceOf[Double] * 100.0 / limit).toInt
    }
  }
  /** The page's memory in words, for `everyui.perf.FrameLog`: its script heap and the most it may grow to, where the
    * engine says (`performance.memory`, Chrome's: rounded unless Chrome is started with `--enable-precise-memory-info`),
    * and how many elements the page holds. */
  def memoryNote(): String = {
    val memory = dom.window.performance.asInstanceOf[js.Dynamic].memory
    val nodes = dom.document.getElementsByTagName("*").length.toString + " nodes"
    if (js.isUndefined(memory) || memory == null) nodes
    else {
      val used = memory.usedJSHeapSize.asInstanceOf[Double]
      val limit = memory.jsHeapSizeLimit.asInstanceOf[Double]
      "heap " + everyui.perf.FrameLog.megabytes(used) + " of " + math.round(limit / 1048576.0).toString + " MB" +
        (if (limit > 0.0) " (" + math.round(used * 100.0 / limit).toString + "%)" else "") + ", " + nodes
    }
  }

  /** How often the display is drawn, in Hz, for where a frame counts as dropped (`everyui.perf.QualityPolicy`): a
    * browser does not say, so it is read from the shortest gap between 30 animation frames running one after another
    * (a frame's time is its vsync's, so none comes sooner than one refresh after the last), asked the first time this
    * is; 0 until then, and in a hidden page, which runs none. */
  def refreshRate(): Double = {
    if (!probing) {
      probing = true
      probe(30, -1.0, Double.MaxValue)
    }
    refreshHz
  }
  private var probing: Boolean = false
  private var refreshHz: Double = 0.0
  private def probe(left: Int, last: Double, shortest: Double): Unit = dom.window.requestAnimationFrame { (at: Double) =>
    val least = if (last >= 0.0 && at > last) math.min(shortest, at - last) else shortest
    if (left > 0) probe(left - 1, at, least)
    else if (least < 1000.0) refreshHz = math.max(24.0, math.min(360.0, 1000.0 / least))
  }
  /** `f` told the message and the stack of every error nothing caught (`error` on the window), and of every promise
    * rejected with nothing to hear it (`unhandledrejection`: "promise: " and its reason). */
  def onUncaught(f: (String, String) => Unit): Unit = {
    dom.window.addEventListener("error", (e: dom.ErrorEvent) => f(e.message, jsStack(e.asInstanceOf[js.Dynamic].error)))
    dom.window.addEventListener("unhandledrejection", (e: dom.Event) => {
      val reason = e.asInstanceOf[js.Dynamic].reason
      f("promise: " + WebErrors.message(reason), jsStack(reason))
    })
  }
  /** The launch beacon and the other certification beacons a Roku channel sends (`beacon`): none here. */
  def launchComplete(): Unit = ()
  def beacon(name: String): Unit = ()
  /** Whether the viewer is signed in: told to a Roku (its Roku Event Dispatcher, certification's 4.3); nothing here. */
  def signedIn(on: Boolean): Unit = ()
  /** `t`'s stack as the browser keeps it (a Scala.js throwable is a JS error), with what caused it. */
  def stackOf(t: Throwable): String = {
    val own = jsStack(t.asInstanceOf[js.Dynamic])
    val cause = t.getCause
    if (cause == null || (cause eq t)) own else own + "\nCaused by: " + cause.toString + "\n" + stackOf(cause)
  }
  private def jsStack(error: js.Dynamic): String =
    if (js.isUndefined(error) || error == null || js.isUndefined(error.stack)) "" else String.valueOf(error.stack)
  /** How many errors nothing caught this page has seen (`error` and `unhandledrejection` on the window), counted from
    * the first time it is asked. */
  def errorsSeen(): Int = {
    if (!hearing) {
      hearing = true
      dom.window.addEventListener("error", (_: dom.Event) => uncaught += 1)
      dom.window.addEventListener("unhandledrejection", (_: dom.Event) => uncaught += 1)
    }
    uncaught
  }
  /** Turns cut off by the platform (a Roku's): none here. */
  def turnsCutOff(): Int = 0
  private var hearing: Boolean = false
  private var uncaught: Int = 0

  /** Whether this platform can take a picture of the app's own window: the page draws its elements again, which takes a
    * moment, so only `everyui.capture.Snapshot.window()` answers with it, never `screenshot()`. */
  def screenshots: Boolean = SnapshotAccess.supported()

  /** What the app is showing, as a PNG in base64, at once: "" always, since a browser draws the page again only in its
    * own time (`Snapshot.window()`). */
  def screenshot(): String = ""

  /** Something large was let go: nothing to do where the runtime collects on its own. */
  def collect(): Unit = ()
  /** Whether `blur` is drawn: it is, but below Full (`everyui.perf.Quality`), where a picture is drawn darker in its
    * place. */
  def blurs(): Boolean = everyui.perf.Quality.effects
  /** Whether text can hold emoji: the system's fonts draw them. */
  def emoji(): Boolean = true
  // nothing here turns speech into words
  /** Whether it can listen: the browser's speech recognizer (the Web Speech API's `SpeechRecognition`: Chrome, Edge,
    * Safari), none in Firefox. Chrome's sends what is said to Google's servers to be turned into words; Safari's may do
    * it on the device. */
  def dictation(): Boolean = !js.isUndefined(recognizer)
  private def recognizer: js.Dynamic = {
    val w = dom.window.asInstanceOf[js.Dynamic]
    if (!js.isUndefined(w.SpeechRecognition)) w.SpeechRecognition else w.webkitSpeechRecognition
  }

  /** One utterance, as words, in the app's language: `heard` hears them as they come (each time the whole of what is
    * heard so far) and whether they are settled, `ended` that it is over (said, stopped, gone wrong, or the microphone
    * refused, which the browser asks for the first time, from the press that starts it). What comes back stops it,
    * what was heard settling. */
  def dictate(heard: (String, Boolean) => Unit, ended: () => Unit): () => Unit =
    if (!dictation()) {
      ended()
      () => ()
    }
    else {
      val r = js.Dynamic.newInstance(recognizer)()
      r.lang = everyui.i18n.Strings.language().code.replace('_', '-')
      r.interimResults = true
      r.continuous = false
      r.maxAlternatives = 1
      var over = false
      def finish(): Unit = if (!over) {
        over = true
        ended()
      }
      r.onresult = (e: js.Dynamic) => {
        val results = e.results
        val n = results.length.asInstanceOf[Int]
        var words = ""
        var settled = n > 0
        var i = 0
        while (i < n) {
          val result = results.selectDynamic(i.toString)
          words = words + result.selectDynamic("0").transcript.asInstanceOf[String]
          if (!result.isFinal.asInstanceOf[Boolean]) settled = false
          i += 1
        }
        heard(words.trim, settled)
      }
      r.onerror = (_: js.Dynamic) => finish()
      r.onend = (_: js.Dynamic) => finish()
      try r.start() catch { case _: Throwable => finish() }
      () => try r.stop() catch { case _: Throwable => finish() }
    }
  def localAddress(): String = ""
  def deviceSerial(): String = ""

  /** Whether this is a build made to be tried, not one people are given (CONSUMING, "A build made to be tried"): one
    * linked for development (`fastLinkJS`), wherever it is served from. */
  def debugBuild: Boolean = scala.scalajs.LinkingInfo.developmentMode

  /** Where the app came from, and which build it is: nothing this platform can say. */
  def installStore(): String = ""
  def appVersion(): Int = 0
  def appVersionName(): String = ""

  /** The device's own caption settings, where it has any: not here. */
  def captionStyle(): Option[everyui.text.CaptionStyle] = None

  def deviceName(): String = AppHosts.current.fold {
    val agent = dom.window.navigator.userAgent
    val browser = if (agent.contains("Edg/")) "Edge" else if (agent.contains("Chrome/")) "Chrome" else if (agent.contains("Firefox/")) "Firefox" else if (agent.contains("Safari/")) "Safari" else "Browser"
    val system = if (agent.contains("Windows")) "Windows" else if (agent.contains("Android")) "Android" else if (agent.contains("iPhone") || agent.contains("iPad")) "iOS" else if (agent.contains("Mac OS")) "macOS" else if (agent.contains("Linux")) "Linux" else ""
    if (system.isEmpty) browser else browser + " on " + system
  }(_.deviceName)

  /** A browser has text fields of its own. */
  def nativeInput(): Boolean = true
  /** Only a platform without text fields asks its keyboard for a value. */
  def editText(title: String, value: String, secure: Boolean, done: String => Unit): Unit = ()
  /** `editText` for a field asking for `autofill` (`Autofill.token`), and holding digits where `numeric`: the same
    * nothing here. */
  def editField(title: String, value: String, secure: Boolean, autofill: String, numeric: Boolean,
                done: String => Unit): Unit = ()

  /** An app's face, served beside the bundled ones in `fonts/`, added to the page's fonts. Where the page preloads it
    * (`<link rel="preload" as="font">`), from that very address, versioned or not, so the preloaded download is the one
    * used rather than a second. A face the page's build declared (PageFaces) is the page's already, with its rules and
    * preload, and is left to them. */
  def registerFont(face: Face): Unit = if (!PageFaces.has(face)) {
    if (PageFaces.declared)
      log(face.family + " " + face.weight.toString + " is not among the faces the build declared (everyuiWebFaces): " +
        "loaded from fonts/" + face.file)
    // an italic face answers for its family's italic runs; a fallback is a family of its own, named after the others
    val options = js.Dynamic.literal(weight = face.weight.toString, style = if (face.italic) "italic" else "normal")
    val font = js.Dynamic.newInstance(js.Dynamic.global.FontFace)(face.family, "url(" + fontAddress(face.file) + ")", options)
    dom.document.asInstanceOf[js.Dynamic].fonts.add(font)
    registered.push(font)
    TextFit.added()
    // fetched from now, not when the first screen waits on it: an app registers its faces as it starts, and whatever
    // it does before its first screen (asking its server for something) no longer holds the download back
    font.load()
  }
  private val registered = js.Array[js.Dynamic]()

  /** A colour emoji face (`Faces.colorEmoji`) added to the page's fonts, where the browser draws COLRv1 in colour
    * (`font-tech(color-COLRv1)`), which is the answer: elsewhere it is not added, so it is never drawn in black. */
  def registerColorEmoji(face: Face): Boolean = {
    val css = js.Dynamic.global.CSS
    val colour = try !js.isUndefined(css) && css.supports("font-tech(color-COLRv1)").asInstanceOf[Boolean]
    catch { case _: Throwable => false }
    if (colour) {
      val options = js.Dynamic.literal(weight = face.weight.toString, style = "normal")
      val source = "url(" + fontAddress(face.file) + ") tech(color-COLRv1)"
      val font = js.Dynamic.newInstance(js.Dynamic.global.FontFace)(face.family, source, options)
      dom.document.asInstanceOf[js.Dynamic].fonts.add(font)
      registered.push(font)
      TextFit.added()
      font.load().`catch`((_: js.Any) => log(face.family + " could not be loaded from fonts/" + face.file))
    }
    colour
  }

  // the page's preload of `file`, as it wrote it (a version after it, say), else the bundled faces' own place
  private def fontAddress(file: String): String = {
    val links = dom.document.querySelectorAll("link[rel=preload][as=font]")
    (0 until links.length).map(links(_).getAttribute("href")).find { href =>
      href != null && href.takeWhile(_ != '?').endsWith("/fonts/" + file)
    }.getOrElse(WebAssets.url("fonts/" + file))
  }

  /** The window in the app's units: its CSS pixels over the size the app is drawn at (everyui.theme.UiScale; on a TV,
    * in its units: 960 by 540 at 1080p), less what a phone's on-screen keyboard covers (VisibleArea). */
  def screenWidth(): Double = dom.window.innerWidth.toDouble / RenderNode.drawnAt
  def screenHeight(): Double = VisibleArea.height() / RenderNode.drawnAt
  /** The window across before the size the app is drawn at (in CSS pixels, on a TV in its units), which the device's
    * text size is held to. */
  def screenRoom(): Double = dom.window.innerWidth.toDouble / RenderNode.hostScale
  /** Screen pixels to a layout unit: the surface's pixels to a CSS pixel (`SurfaceRatio`: the browser's device pixel
    * ratio, 2 on a HiDPI screen, where the resolution query agrees, else what the query matches: 1 on webOS 3's 1080p
    * web plane, whose engine says 2), times the size the app is drawn at: 2 on an LG at 1080p, as on Android TV, where
    * an image asked for by its width in pixels stays sharp and no larger. */
  def pixelRatio(): Double = {
    val reported = dom.window.devicePixelRatio
    if (reported != ratioOf._1) ratioOf = (reported, SurfaceRatio.of(reported, atLeast))
    ratioOf._2 * RenderNode.drawnAt
  }
  // the ratio worked out for the last device pixel ratio said (it changes with a desktop's zoom and screen)
  private var ratioOf = (-1.0, 1.0)
  private def atLeast(r: Double): Option[Boolean] = {
    val query = dom.window.matchMedia("(-webkit-min-device-pixel-ratio: " + r + ")")
    if (query.media == "not all") None else Some(query.matches)
  }

  /** The app drawn `factor` times its size (everyui.theme.UiScale), as the browser's zoom draws a page: the root
    * scaled from its top left and laid out in the window over it, its edges the window's. The browser's own zoom is
    * under it, multiplied. Under a transform a node's box on the screen is scaled with it, and so is read over it
    * (`getWidth`); a pointer's place too. The page's stylesheets have it too, as `--everyui-ui-scale` on the page's
    * root, for what a guest draws over the page outside the app's root (Monaco's tooltips and menus). */
  def setUiScale(factor: Double): Unit = {
    chosenScale = factor
    RenderNode.measureHost()
    drawAt(factor)
  }
  private var chosenScale = 1.0
  // on a TV, the screen measured again as the window changes size, before the app hears of it (`onResize`, heard after
  // this, which is listened for as the backend starts), and the root scaled again where its units changed
  AppHosts.current.foreach { _ =>
    RenderNode.measureHost()
    dom.window.addEventListener("resize", (_: dom.Event) => if (RenderNode.measureHost()) drawAt(chosenScale))
  }

  // the app's root drawn at `factor` times its size and, on a TV, its units' size (RenderNode.hostScale)
  private def drawAt(factor: Double): Unit = {
    val at = factor * RenderNode.hostScale
    dom.document.documentElement.asInstanceOf[html.Element].style.setProperty("--everyui-ui-scale", at.toString)
    val app = dom.document.getElementById("app").asInstanceOf[html.Element]
    if (app != null) {
      if (at == 1.0) {
        app.style.removeProperty("scale")
        app.style.width = "100%"
        app.style.height = "100%"
      }
      else {
        app.style.setProperty("scale", at.toString)
        app.style.width = "calc(100% / " + at.toString + ")"
        app.style.height = "calc(100% / " + at.toString + ")"
      }
      // where the page has no `scale` (Chromium 104), the start of the root's `transform`, before its own
      if (!WebFeatures.transformProperties) {
        RenderNode.rootScale = if (at == 1.0) "" else "scale(" + at.toString + ") "
        app.style.transform = RenderNode.rootScale + app.style.transform.replaceFirst("^scale\\([^)]*\\) ?", "")
      }
    }
  }

  /** `?freeze=<seconds>` in the page URL: step the animation that far on a virtual clock and stop (tools/check.sh).
    * Negative when absent. */
  def freezeSeconds(): Double = {
    launchArg("freeze").toDoubleOption.getOrElse(-1.0)
  }

  /** The frozen frame is complete. (tools/check.sh screenshots the page itself.) */
  def frozen(): Unit = ()

  /** No other apps to know of here. */
  def installedApps(ids: List[String]): List[String] = Nil

  /** No media servers to find from a page: a browser can send no UDP. */
  def findMediaServers(seconds: Double, found: List[everyui.MediaServer] => Unit): Unit = later(() => found(Nil))

  /** What the app was launched with: on a TV, the parameters the system launched it with (webOS's `launchParams`, and
    * from a launch while it runs on, those of that launch, as on a Roku), else `?name=value` in the page URL; "" for a
    * name not given. How a launch chooses a demo (`demo`) and hands it a URL (`socket`). */
  def launchArg(name: String): String =
    if (!launchWords(name)) "" else tvLaunch.flatMap(_.get(name)).orElse(WebFeatures.query(name)).getOrElse("")

  /** Which of the words a launch says count, by name (`path`, `debug`, the app's own), for `launchArg`, `onLaunch` and what
    * EveryUI itself reads (`freeze`, `debug` and the rest): every one until the app says otherwise, once, as the first
    * thing it does. Anyone can write a link to a page, with words of their own in its
    * address, so a release says which it answers. (0.1.126)
    *
    * {{{ Platform.launchWords = name => name == "path" || name == "data" }}} */
  var launchWords: String => Boolean = _ => true

  // a TV's launch parameters, the latest launch's, or None off a TV
  private var tvLaunch: Option[Map[String, String]] = AppHosts.current.map(_.launchParams())

  /** Each launch that reaches the app once it is running, with what it was launched with (a Roku's resume or deep
    * link, an Android intent): on a TV, the system launching it again while it runs (webOS's `webOSRelaunch`), where
    * the launch says something (a return from the launcher with no parameters is not one); `launchArg` reads its values
    * from then on. Nothing launches a page in a browser again, so there it is never called. */
  def onLaunch(f: Map[String, String] => Unit): () => Unit = {
    launchers = launchers :+ f
    () => launchers = launchers.filterNot(_ eq f)
  }

  /** Each deep link the app is given, as a Roku's deep linking has it (`contentId`, `mediaType`): on a TV, the one it
    * was launched with, a turn after this is asked, and any it is launched with while it runs, where its parameters
    * hold a `contentId`. Never in a browser. */
  def onDeepLink(f: (String, String) => Unit): Unit = {
    linkers = linkers :+ f
    tvLaunch.foreach(p => p.get("contentId").filter(_.nonEmpty).foreach(id =>
      later(() => f(id, p.getOrElse("mediaType", "")))))
  }

  /** The launch told, with those of its parameters that count (`launchWords`); not one that says nothing else. */
  def launched(params: Map[String, String]): Unit = {
    val counted = params.filter(p => launchWords(p._1))
    if (counted.nonEmpty || params.isEmpty) launchers.foreach(f => f(counted))
  }

  private var launchers: List[Map[String, String] => Unit] = Nil
  private var linkers: List[(String, String) => Unit] = Nil

  // on a TV, any other `<a>` (a guest's, a page's HTML) that a click would follow is opened by `openUrl` instead: the
  // app's own window never goes to another site, which has no way back there (by its parents: Chromium 38 has no
  // `closest`)
  AppHosts.current.foreach(_ => dom.window.addEventListener("click", (e: dom.MouseEvent) => if (!e.defaultPrevented) {
    var at = e.target.asInstanceOf[dom.Node]
    while (at != null && !(at.isInstanceOf[dom.Element] && at.asInstanceOf[dom.Element].tagName == "A" &&
      at.asInstanceOf[dom.Element].hasAttribute("href"))) at = at.parentNode
    if (at != null) {
      e.preventDefault()
      openUrl(at.asInstanceOf[dom.Element].getAttribute("href"))
    }
  }))

  // the TV's launches while the app runs, and its remote's pointer showing and hiding
  AppHosts.current.foreach(_.listen(params => if (params.nonEmpty) {
    tvLaunch = Some(params)
    launched(params)
    params.get("contentId").filter(_.nonEmpty).foreach(id => linkers.foreach(f => f(id, params.getOrElse("mediaType", ""))))
  }, shown => everyui.focus.Focus.remotePointer @= shown))

  /** Which build of the app is running: "wasm" when it was linked to WebAssembly, "js" otherwise. Fixed when the
    * app is linked, so it cannot disagree with what the page loaded; `everyui.sbt.WasmLoader`'s loader says the same
    * in `window.everyuiBuild`. For an about box or a log line. */
  val build: String = if (scala.scalajs.LinkingInfo.isWebAssembly) "wasm" else "js"

  /** A page has nowhere to exit to; a demo that is done just stops. An app on a TV closes. */
  def quit(): Unit = AppHosts.current.foreach(_.quit())

  /** `millis` since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
  def localDateTime(millis: Long): String = {
    val d = new js.Date(millis.toDouble)
    def two(n: Int): String = if (n < 10) "0" + n.toString else n.toString
    d.getFullYear().toInt.toString + "-" + two(d.getMonth().toInt + 1) + "-" + two(d.getDate().toInt) + " " +
      two(d.getHours().toInt) + ":" + two(d.getMinutes().toInt) + ":" + two(d.getSeconds().toInt)
  }

  /** How far the device's clock is ahead of UTC at `millis`, in milliseconds (everyui.date.LocalClock keeps it): the
    * local date and time `localDateTime` gives, read as though it were UTC, less the moment to the second. */
  def zoneOffset(millis: Long): Long = {
    val d = new js.Date(millis.toDouble)
    val local = js.Date.UTC(d.getFullYear().toInt, d.getMonth().toInt, d.getDate().toInt, d.getHours().toInt,
      d.getMinutes().toInt, d.getSeconds().toInt)
    local.toLong - (millis - Math.floorMod(millis, 1000L))
  }

  /** `millis`: a browser does not say when its zone's offset changes, so LocalClock checks a span at its ends. */
  def zoneChangeAfter(millis: Long): Long = millis

  /** The WebSocket origin of the page itself (`ws://host:port`), so an app served by its own server needs no address. */
  /** Where this app's server is, to resolve its relative URLs against: the page's origin ("https://example.com"). */
  /** An app packaged for a TV is loaded from its own files, from no server: there, as on a Roku, what the app set as
    * the setting "everyui.origin", else "". */
  def origin(): String = if (packaged) setting("everyui.origin") else dom.window.location.origin

  /** "" in an app packaged for a TV, which names its server. */
  def webSocketOrigin(): String = if (packaged) "" else {
    val l = dom.window.location
    (if (l.protocol == "https:") "wss://" else "ws://") + l.host
  }

  // an app packaged for a TV, loaded from the files it was installed with
  private def packaged: Boolean = AppHosts.current.nonEmpty && dom.window.location.protocol == "file:"

  /** Called whenever the window changes size. */
  /** Every key on the page, by its DOM name, pressed or released; a key the hook takes is kept from the browser. One a
    * field types is left to it whatever the hook made of it (`RenderNode.fieldKey`), unless it is held with Alt (not Ctrl,
    * nor AltGr) and ran a command: left to Firefox, Alt+T opened its Tools menu too, and on a Mac its character was typed. */
  def onKey(f: (String, Boolean) => Boolean): Unit = {
    WebKeys.follow()
    def hear(e: dom.KeyboardEvent, pressed: Boolean): Unit = {
      // a field whose keyboard on the screen went down by itself, let go before a key of the remote's goes on from it
      if (pressed && keyboard.letsGo(RenderNode.keyName(e), appField())) letGo()
      held = everyui.event.Modifiers(e.ctrlKey, e.metaKey, e.altKey, e.shiftKey)
      embedded = RenderNode.embedOf(dom.document.activeElement)
      option = WebKeys.option(e)
      if (pressed) WebKeys.heard(e)
      repeating = e.repeat
      // an input method's words being composed: Chrome and Firefox say so, and Safari's Enter that ends them says 229
      composing = e.asInstanceOf[js.Dynamic].isComposing.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false) || e.keyCode == 229
      // a press timed to the frame that answers it, where it is measured
      if (pressed && everyui.perf.Perf.on) everyui.perf.Perf.keyed()
      // what a field of the app's types, or moves its caret by, is the field's whatever the app made of it: the field the
      // key came to, asked before the app hears it, since a key the app takes may put the focus in a field (E on a
      // queued message edits it in the composer's field), which must not then type it as well
      val typed = RenderNode.fieldKey(e)
      val name = RenderNode.keyName(e)
      RenderNode.inKey = pressed
      val taken = try f(name, pressed) finally {
        RenderNode.inKey = false
        option = everyui.event.OptionKey.none
      }
      if (pressed && name == "Enter") RenderNode.enterTaken = taken
      if (taken && (!typed || (WebKeys.alt(e) && everyui.keymap.Keymap.ran))) e.preventDefault()
      else if (leaves(name, pressed, taken)) e.preventDefault()
    }
    // Back that nothing in the app answered, in an app's host (a TV): the app leaves, as the system's own back would
    def leaves(name: String, pressed: Boolean, taken: Boolean): Boolean =
      !taken && pressed && everyui.event.Keys.of(name) == everyui.event.Key.Back && AppHosts.current.exists { host =>
        host.exit()
        true
      }
    // the system's keyboard on the screen shown and hidden (a TV's: SystemKeyboard)
    AppHosts.current.foreach(_.hearKeyboard(shown => keyboard.shown(shown, appField())))
    // the keys a host sends itself (a shell's bridge), heard as the page's own are
    AppHosts.current.foreach(_.hearKeys((name, pressed) => {
      held = everyui.event.Modifiers(false, false, false, false)
      embedded = ""
      repeating = false
      composing = false
      RenderNode.inKey = pressed
      val taken = try f(name, pressed) finally RenderNode.inKey = false
      leaves(name, pressed, taken)
      ()
    }))
    // a TV's remote saying its pointer showed or hid with a key (webOS 1) says only that
    def pointerKey(e: dom.KeyboardEvent): Option[Boolean] = AppHosts.current.flatMap(_.pointerKey(e.keyCode))
    // in a TV's runtime, heard on the window as they come down to the page, before anything there: LG's webOS TV
    // Simulator keeps the keys that reach the page from it while its keyboard is up (stopping them at the window), and a
    // Back or an arrow that reaches the page while a field is typed in still ends the typing (TextInput) and goes on
    val target: dom.EventTarget = if (AppHosts.current.nonEmpty) dom.window else dom.document
    val first = AppHosts.current.nonEmpty
    target.addEventListener("keydown", (e: dom.KeyboardEvent) =>
      pointerKey(e).fold(hear(e, true))(shown => everyui.focus.Focus.remotePointer @= shown), first)
    target.addEventListener("keyup", (e: dom.KeyboardEvent) => if (pointerKey(e).isEmpty) hear(e, false), first)
    // a mouse's back and forward buttons are keys too, never an embed's (NavButtons)
    NavButtons.hear((name, pressed, e) => {
      held = everyui.event.Modifiers(e.ctrlKey, e.metaKey, e.altKey, e.shiftKey)
      embedded = ""
      repeating = false
      composing = false
      f(name, pressed)
    })
    NavButtons.listen(dom.window)
  }

  // the system's keyboard on the screen, as a TV's runtime says it shows and hides
  private val keyboard = new SystemKeyboard
  // an app's field has the page's focus (not an embed's)
  private def appField(): Boolean = {
    val active = dom.document.activeElement
    RenderNode.editable(active) && RenderNode.embedOf(active).isEmpty
  }
  // the page's focus taken from the app's field, as the app takes it (`focusInput`): the field's typing over, the
  // focus layer's focus left on it
  private def letGo(): Unit = {
    FieldBlur.blurring = true
    try dom.document.activeElement.asInstanceOf[dom.html.Element].blur() finally FieldBlur.blurring = false
  }

  private var held = everyui.event.Modifiers(false, false, false, false)
  private var button = 0

  /** The button of the pointer event being reported: 0 the primary, 1 the middle, 2 the secondary. */
  /** Which of the page's pointer events is being reported: the same number for each component one climbs through (the
    * event marked with it as it is first heard), a new one for the next (`Pointer.blocks`). */
  def pointerEvent(): Long = pointerSerial
  private var pointerSerial = 0L
  private var pointerSerials = 0L
  def pointerButton(): Int = button
  private var finger = false
  /** Whether the pointer event being reported is a finger on the screen (`PointerEvent.finger`): its pointer type,
    * whatever the device has besides (a touch laptop, a tablet with a trackpad, a browser's phone emulation). */
  def pointerFinger(): Boolean = finger
  // whether the last press heard was a finger's
  private var pressedByFinger = false

  /** A pointer event about to be heard: its button, the modifiers held with it, and whether a finger made it. A click
    * or a context menu is a pointer event of its own in today's browsers, saying what made it (none, from the keys);
    * a browser where it is a plain mouse event says nothing, and it is taken to be the last press's: a tap's click is
    * a finger's. */
  private[render] def pointed(e: dom.MouseEvent): Unit = {
    val marked = e.asInstanceOf[js.Dynamic]
    if (js.isUndefined(marked.everyuiSerial)) {
      pointerSerials += 1
      marked.everyuiSerial = pointerSerials.toDouble
    }
    pointerSerial = marked.everyuiSerial.asInstanceOf[Double].toLong
    held = everyui.event.Modifiers(e.ctrlKey, e.metaKey, e.altKey, e.shiftKey)
    button = if (e.button == 1 || e.button == 2) e.button else 0
    val kind = e.asInstanceOf[js.Dynamic].pointerType.asInstanceOf[js.UndefOr[String]]
    finger = kind.map(_ == "touch").getOrElse(pressedByFinger)
    if (e.`type` == "pointerdown") pressedByFinger = finger
  }
  private var embedded = ""

  /** The modifiers held with the key being reported. */
  def modifiers(): everyui.event.Modifiers = held
  private var option = everyui.event.OptionKey.none
  /** What Option makes of the key being reported, on a Mac (`WebKeys.option`). */
  def optionKey(): everyui.event.OptionKey = option
  private var repeating = false
  /** Whether the key being reported is one held down repeating (`KeyboardEvent.repeat`). */
  def keyRepeat(): Boolean = repeating
  private var composing = false
  /** Whether the key being reported belongs to an input method composing words (`KeyboardEvent.isComposing`): its
    * Enter chooses the words rather than sending them. */
  def keyComposing(): Boolean = composing

  /** The embed the key being reported is meant for, "" for none (`RenderNode.embedOf`). */
  def keyEmbed(): String = embedded

  /** Whether shortcuts are made with Command rather than Ctrl here: a Mac, an iPhone or an iPad. */
  def commandKey(): Boolean = {
    val agent = dom.window.navigator.userAgent
    agent.contains("Mac OS") || agent.contains("Macintosh") || agent.contains("iPhone") || agent.contains("iPad")
  }

  /** `f` told whenever the screen changes: the window resized, a phone's keyboard opened or closed. */
  def onResize(f: () => Unit): Unit = VisibleArea.onChange(f)

  // The same four the Roku backend reaches through BrightScript intrinsics.
  /** A number from 0 up to 1, at random. */
  def random(): Double = math.random()
  def sqrt(x: Double): Double = math.sqrt(x)
  def pow(x: Double, y: Double): Double = math.pow(x, y)
  def sin(x: Double): Double = math.sin(x)
  def cos(x: Double): Double = math.cos(x)

  /** A site-absolute asset path (`/images/icon.png`), made relative to the page so the bundle works wherever
    * it is served, and found under a sealed bundle's base (WebAssets). */
  def resolvePath(path: String): String = WebAssets.url(path.stripPrefix("/"))

  /** Load `uri` and report its natural size (0 x 0 if it cannot). */
  def loadImage(uri: String, loaded: (Double, Double) => Unit): Unit = {
    val img = dom.document.createElement("img").asInstanceOf[html.Image]
    img.addEventListener("load", (_: dom.Event) => loaded(img.naturalWidth.toDouble, img.naturalHeight.toDouble))
    // one that will not load says so, as 0 x 0, as the other backends do: left unanswered, a picture that failed could
    // not be told from one still coming (the browser does not say whether it came and could not be decoded, or never
    // came: logged once as the first, as the other backends log it)
    img.addEventListener("error", (_: dom.Event) => {
      everyui.image.SvgImage.undecoded(uri)
      loaded(0.0, 0.0)
    })
    img.src = uri
  }

  /** The picture at `uri` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row): what words over
    * it are judged against (`everyui.access.Access`). Drawn on a canvas eight times as fine and each cell's pixels
    * averaged, so a star does not make a cell. Nothing where it cannot be read: one that will not load, or from
    * another site that does not allow its pixels to be read (the canvas is tainted). */
  def pictureCells(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit = {
    val img = dom.document.createElement("img").asInstanceOf[html.Image]
    img.asInstanceOf[js.Dynamic].crossOrigin = "anonymous"
    img.addEventListener("load", (_: dom.Event) => read(try {
      val (w, h) = (across * 8, down * 8)
      val canvas = dom.document.createElement("canvas").asInstanceOf[html.Canvas]
      canvas.width = w
      canvas.height = h
      val g = canvas.getContext("2d").asInstanceOf[dom.CanvasRenderingContext2D]
      g.drawImage(img, 0.0, 0.0, w.toDouble, h.toDouble)
      val px = g.getImageData(0.0, 0.0, w.toDouble, h.toDouble).data
      (0 until across * down).toList.map { cell =>
        val (cx, cy) = (cell % across, cell / across)
        var (r, gr, b) = (0, 0, 0)
        var y = cy * 8
        while (y < cy * 8 + 8) {
          var x = cx * 8
          while (x < cx * 8 + 8) {
            val at = (y * w + x) * 4
            r += px(at)
            gr += px(at + 1)
            b += px(at + 2)
            x += 1
          }
          y += 1
        }
        ((r / 64) << 16) | ((gr / 64) << 8) | (b / 64)
      }
    } catch {
      case _: Throwable => Nil
    }))
    img.addEventListener("error", (_: dom.Event) => read(Nil))
    img.src = uri
  }

  /** Call `loaded` once a bundled face (index.html's `@font-face`) is usable. */
  def loadFont(family: String, weight: Int, loaded: () => Unit): Unit = {
    val done: js.Function1[js.Any, Unit] = _ => loaded()
    dom.document.asInstanceOf[js.Dynamic].fonts
      .load(weight.toString + " 24px '" + family + "'")
      .applyDynamic("then")(done, done)
  }

  /** Run `f` once the faces the app starts with have loaded, so text measures with its
    * real font rather than a fallback. (The Roku loads fonts synchronously.) */
  def whenFontsReady(f: () => Unit): Unit = {
    val fonts = dom.document.asInstanceOf[js.Dynamic].fonts
    // those the page's build said to wait for, else the bundled faces a page writing its own rules has
    val start = if (PageFaces.declared) js.Array(PageFaces.start*)
      else js.Array("400 24px 'Open Sans'", "600 24px 'Open Sans'", "400 24px 'Material Icons'")
    val loads = start.map(face => fonts.load(face)) ++ registered.map(font => font.load())
    // and then a frame drawn with them: what the server wrote into the page is painted in its own faces (a headline
    // that waited for its face) before the app, built at once, draws over it
    val done: js.Function1[js.Any, Unit] = _ => afterFirstPaint(f)
    js.Dynamic.global.Promise.all(loads).applyDynamic("then")(done, done)
  }

  /** Frames as the platform measured them: not here, where the app times its own frames instead. */
  def frameTimings(f: (Double, Double) => Unit): Boolean = false
  /** Frames on demand (`everyui.task.Frames`): the app asks for each frame it needs, and asks for none while nothing
    * moves or changes. */
  def framesOnDemand(): Boolean = true
  /** `f` once, just before the browser draws its next frame. */
  def nextFrame(f: () => Unit): Unit = dom.window.requestAnimationFrame(_ => f())
  def animate(tick: () => Unit): Unit = {
    lazy val frame: Double => Unit = _ =>
      tick()
      dom.window.requestAnimationFrame(frame)
    dom.window.requestAnimationFrame(frame)
  }
}
