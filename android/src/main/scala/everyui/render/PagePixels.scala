package everyui.render

import android.webkit.WebView

/** How many pixels a web view is laid out with, a page's (Nodes.web) or an embed's (EmbedView).
  *
  * The render root is scaled by the display's density and the size the app is drawn at (everyui.theme.UiScale), and a web
  * view in it would be scaled by the density a second time by its own CSS pixels: so it is laid out that much larger and
  * shrunk back (`laid`), which leaves one CSS pixel for one unit of the app's. Laid out larger by the density alone, it
  * was drawn with fewer pixels than it is shown with where the app is drawn larger, and the picture of it enlarged. So it
  * is laid out with the pixels it is shown with, and its page drawn at that size by the engine: `setInitialScale`, by which
  * the engine divides the width it lays the page out in, so the page is as wide in CSS pixels as it was (to the nearest:
  * the engine takes a whole percentage), its `devicePixelRatio` and its text size the same.
  *
  * The engine does so for a page that is laid out in its view's width, which is what its viewport says (`PageViewport`) and is
  * known only once the page is here. One that turns out to say otherwise is laid out as it was. On the main thread. */
private[render] final class PagePixels(page: WebView) {
  /** How many of its own pixels it is laid out with for a unit of the app's, and so how much it is shrunk back by. */
  def laid: Double = by
  private var by = 1.0
  // the size it was given, in the app's units (below 0 not given), what the page's viewport allows, and the percentage
  // the engine was told last
  private var wide = -1.0
  private var high = -1.0
  // (taken to fit until one says it does not, as nearly all do: a page is then right from its first frame, where it was
  // laid out a second time once it had said so)
  private var fits = true
  private var percent = 0

  /** `units` across (or down, `across` off) as the view's own pixels, and kept, for as `laid` changes. */
  def sized(units: Double, across: Boolean): Int = {
    if (across) wide = units else high = units
    pixels(units)
  }
  private def pixels(units: Double): Int = math.max(0L, math.round(units * laid)).toInt

  /** Laid out for the size the app is drawn at now, and shrunk back by as much from its top left. */
  def settle(): Unit = {
    val density = page.getResources.getDisplayMetrics.density.toDouble
    val larger = if (fits && Host.density > 0.0) PageViewport.larger(Host.scale / Host.density) else 1.0
    val to = density * larger
    page.setPivotX(0f)
    page.setPivotY(0f)
    // (a scale of its own, or its motion's, kept)
    page.setScaleX((page.getScaleX * laid / to).toFloat)
    page.setScaleY((page.getScaleY * laid / to).toFloat)
    if (to != laid) {
      by = to
      val params = page.getLayoutParams
      if (params != null && (wide >= 0.0 || high >= 0.0)) {
        if (wide >= 0.0) params.width = pixels(wide)
        if (high >= 0.0) params.height = pixels(high)
        page.setLayoutParams(params)
      }
    }
    // (100 of them one pixel to a CSS pixel; 0 the engine's own)
    val now = if (larger == 1.0) 0 else math.round(100.0 * to).toInt
    if (now != percent) {
      percent = now
      tell()
    }
  }

  // The engine told its scale once the view has the size that goes with it: a page open as its view grows is enlarged by
  // as much as it grew, and told the scale before that it was enlarged by it twice. Told after, it starts again from it.
  private var told = 0
  private var waits = false
  private def tell(): Unit = {
    val params = page.getLayoutParams
    val sized = params == null || params.width < 0 || page.getWidth == params.width
    if (sized) {
      if (told != percent) {
        told = percent
        page.setInitialScale(percent)
      }
    }
    else if (!waits) {
      waits = true
      page.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener {
        def onLayoutChange(v: android.view.View, l: Int, t: Int, r: Int, b: Int, wl: Int, wt: Int, wr: Int, wb: Int): Unit = {
          page.removeOnLayoutChangeListener(this)
          waits = false
          // (the engine hears of the size in the same layout: told on the turn after)
          page.post(() => tell())
          ()
        }
      })
    }
  }

  /** In the place of `old`, a page's view before this one: its size, and its own scale. */
  def takeOver(old: PagePixels, scaleX: Float, scaleY: Float): Unit = {
    wide = old.wide
    high = old.high
    page.setScaleX((scaleX * old.laid / laid).toFloat)
    page.setScaleY((scaleY * old.laid / laid).toFloat)
    val params = page.getLayoutParams
    if (params != null && (wide >= 0.0 || high >= 0.0)) {
      if (wide >= 0.0) params.width = pixels(wide)
      if (high >= 0.0) params.height = pixels(high)
      page.setLayoutParams(params)
    }
  }

  /** Another page comes: nothing is known of its viewport, and it is taken to fit. */
  def started(): Unit = take(true)

  /** The page is here, or all of it is: asked what its viewport says. `guest`: an embed's own page, whose word that it is
    * not to be enlarged by a pinch is taken out first, as it holds the engine's scale too, and no pinch enlarges a page here. */
  def came(guest: Boolean): Unit =
    page.evaluateJavascript(PageViewport.ask(guest), said => take(PageViewport.fits(PageViewport.unquoted(said))))

  private def take(on: Boolean): Unit = if (on != fits) {
    fits = on
    settle()
  }
}

private[render] object PagePixels {
  // the view's own tag it is kept under, which goes with the view (an id as the app's resources have, of no resource)
  private val key = 0x7e455550

  /** `page`'s, made the first time it is asked for. */
  def of(page: WebView): PagePixels = page.getTag(key) match {
    case kept: PagePixels => kept
    case _ =>
      val made = new PagePixels(page)
      page.setTag(key, made)
      made
  }
}
