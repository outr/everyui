package everyui.render

import everyui.component.ImageView
import everyui.file.Files
import everyui.image.MovingPicture
import org.scalajs.dom
import org.scalajs.dom.html

import scala.scalajs.js
import scala.scalajs.js.typedarray.{ArrayBuffer, Int8Array}

/** An `img` whose picture is stopped, or asked whether it moves (`RenderNode.setImagePlaying`, `hearImageMoves`): made
  * for one only then, as the browser plays what it is given, and rests what is out of sight, by itself.
  *
  * A browser with `image-animation` (CSS Image Animation) stops the picture itself, at the frame it is at. Any other has
  * no way to, so the `img` draws its picture out of its own box (`covers`, as a tinted one does) and a canvas laid right
  * after it, over it, draws the first frame: what every browser draws on a canvas of a picture that moves, wherever that
  * has got to, and from another site too, as nothing is read back from it. The `img` keeps its place, its size, its
  * words and its presses; the canvas takes its style as that is set (a MutationObserver: before the frame is drawn),
  * its corners, blur, fit and opacity with it, and its tint (`tinted`). Stopped before its picture comes, nothing of it
  * is seen until its first frame is. Played again, the canvas goes and the browser's own picture shows, from wherever
  * the browser has it. `changed` is told as `covers` changes. */
private[render] final class MovingImage(img: html.Image, changed: () => Unit) {
  private var playing = true
  private var hides = false
  private var canvas: html.Canvas = null
  private var watcher: js.Dynamic = null
  // how large the picture is on the canvas, of its own size, and the style the canvas has of the img's
  private var share = 0.0
  private var copied = ""
  private var colour = ""
  // a picture that came with no size of its own (some SVGs): left to the img
  private var unsized = ""
  private var heard: Boolean => Unit = null
  private var told = false
  private var lookedAt = ""

  private def source: String = Option(img.getAttribute("src")).getOrElse("")
  private def loaded: Boolean = img.complete && img.naturalWidth > 0

  private val answered: js.Function1[dom.Event, Unit] = e => {
    if (loaded) unsized = "" else if (e.`type` == "load") unsized = source
    settle()
    // (failed, with nothing put back in its place: the canvas shows no more of the one before than the img does)
    if (loaded) look() else if (img.complete) clear()
  }
  img.addEventListener("load", answered)
  img.addEventListener("error", answered)

  /** Whether the `img`'s own picture is to be drawn out of its box, a canvas drawing it instead. */
  def covers: Boolean = hides

  /** Its picture playing, or stopped. */
  def play(on: Boolean): Unit = if (on != playing) {
    playing = on
    // (`running` goes on from the frame it stopped at, where `normal` would be wherever others of the picture are)
    if (MovingImage.stops) img.style.setProperty("image-animation", if (on) "running" else "paused") else settle()
  }

  /** `f` told whether its picture moves, now and as that changes. */
  def hear(f: Boolean => Unit): Unit = {
    heard = f
    f(told)
    if (loaded) look()
  }

  /** The `img` given another address, or none. */
  def asked(): Unit = {
    lookedAt = ""
    unsized = ""
    tell(false)
    settle()
    if (loaded) look()
  }

  /** Drawn in one colour (CSS's), or as it is for "". */
  def tinted(css: String): Unit = {
    colour = css
    if (hides && loaded) draw()
  }

  /** The canvas right after the `img`, in the box holding it now, as it is styled now. */
  def place(): Unit = if (canvas != null) {
    val parent = img.parentNode
    if (parent == null) { if (canvas.parentNode != null) canvas.parentNode.removeChild(canvas) }
    else if (!(canvas.parentNode eq parent) || !(img.nextSibling eq canvas)) parent.insertBefore(canvas, img.nextSibling)
    val style = img.style.cssText + (if (img.hasAttribute("hidden")) ";display:none" else "")
    if (style != copied) {
      copied = style
      canvas.style.cssText = style
      // (the box's own ground, edge and shadow are the img's still)
      List("object-position" -> "", "background-color" -> "transparent", "background-image" -> "none",
        "box-shadow" -> "none", "pointer-events" -> "none").foreach { case (p, v) => canvas.style.setProperty(p, v) }
      // drawn again where it is shown larger than it was drawn
      if (loaded && wanted > share * 1.01) draw()
    }
  }

  // stopped or not, as it is to be with the picture there now
  private def settle(): Unit = {
    val was = hides
    hides = !playing && !MovingImage.stops && ImageView.mayMove(source) && source != unsized
    // (one drawn stays until the next has come)
    if (!hides) clear() else if (loaded) draw()
    if (hides != was) changed()
  }

  // the share of its own size its picture is drawn at: covering its box in the screen's pixels, and never larger
  private def wanted: Double = {
    val ratio = Platform.pixelRatio()
    def across(css: String, own: Int): Double =
      Option(css).flatMap(_.stripSuffix("px").toDoubleOption).getOrElse(own.toDouble) * ratio
    val covering = math.max(across(img.style.width, img.width) / img.naturalWidth,
      across(img.style.height, img.height) / img.naturalHeight)
    if (covering > 0.0) math.min(1.0, covering) else 1.0
  }

  private def draw(): Unit = {
    if (canvas == null) make()
    share = wanted
    canvas.width = math.max(1, math.ceil(img.naturalWidth * share).toInt)
    canvas.height = math.max(1, math.ceil(img.naturalHeight * share).toInt)
    val (w, h) = (canvas.width.toDouble, canvas.height.toDouble)
    val g = canvas.getContext("2d").asInstanceOf[dom.CanvasRenderingContext2D]
    g.asInstanceOf[js.Dynamic].imageSmoothingQuality = "high"
    // (a picture gone bad since it loaded throws: nothing is drawn)
    try g.drawImage(img, 0.0, 0.0, w, h) catch { case _: js.JavaScriptException => () }
    if (colour.nonEmpty) {
      g.globalCompositeOperation = "source-in"
      g.fillStyle = colour
      g.fillRect(0.0, 0.0, w, h)
    }
    place()
  }

  private def make(): Unit = {
    canvas = dom.document.createElement("canvas").asInstanceOf[html.Canvas]
    canvas.className = MovingImage.name
    canvas.setAttribute("aria-hidden", "true")
    copied = ""
    MovingImage.live += 1
    WebFeatures.global("MutationObserver").foreach { observer =>
      val seen: js.Function0[Unit] = () => place()
      watcher = js.Dynamic.newInstance(observer)(seen)
      watcher.observe(img, js.Dynamic.literal(attributes = true, attributeFilter = js.Array("style", "hidden")))
    }
  }

  private def clear(): Unit = if (canvas != null) {
    if (watcher != null) watcher.disconnect()
    watcher = null
    if (canvas.parentNode != null) canvas.parentNode.removeChild(canvas)
    canvas = null
    MovingImage.live -= 1
  }

  private def tell(moves: Boolean): Unit = if (moves != told) {
    told = moves
    if (heard != null) heard(moves)
  }

  // whether the picture that has come moves, once somebody asks: read from its bytes, which the browser has in its cache
  // by now. Where they may not be read (another site that does not allow it, a policy that refuses it) one named .gif, or
  // given to `Files.source` as one, is taken to move, and any other not to
  private def look(): Unit = if (heard != null && lookedAt != source) {
    val at = source
    lookedAt = at
    def answer(moves: Boolean): Unit = if (lookedAt == at && source == at) tell(moves)
    def guess(): Unit = answer(Files.typeOf(at).contains("image/gif"))
    if (!ImageView.mayMove(at)) answer(false)
    else if (at.startsWith("data:")) answer(everyui.image.DataAddress(at).exists(read => MovingPicture.moves(read._2)))
    else {
      val failed: js.Function1[Any, Unit] = _ => guess()
      try {
        WebFetch.response(at, js.Dynamic.literal(cache = "force-cache")).`then`[Unit]((r: dom.Response) =>
          if (!r.ok) guess()
          else {
            r.arrayBuffer().`then`[Unit]((b: ArrayBuffer) => answer(MovingPicture.moves(new Int8Array(b).toArray)),
              js.defined(failed): js.UndefOr[js.Function1[Any, Unit]])
            ()
          },
          js.defined(failed): js.UndefOr[js.Function1[Any, Unit]])
        ()
      }
      catch { case _: js.JavaScriptException => guess() }
    }
  }
}

private[render] object MovingImage {
  /** The class of each canvas standing in for a stopped picture, which `RenderNode.insert` counts no child of its
    * box. */
  val name: String = "everyui-still"

  /** How many such canvases there are: 0 where none is, so `RenderNode.insert` counts as before. */
  var live: Int = 0

  // whether the browser stops a picture itself
  private lazy val stops: Boolean = WebFeatures.css("image-animation", "paused")
}
