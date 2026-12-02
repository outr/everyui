package everyui.render

import org.scalajs.dom

import scala.scalajs.js

/** What is under a still mouse, looked at again once something on the page moved, changed size, was shown, hidden,
  * put on or taken off: a browser says the pointer came onto something or went off it only as the pointer moves (or
  * what it was over is taken away), so a card a list moved up under a still mouse was not over until the mouse moved,
  * the tools it shows while over hidden and a click on them landing on the card. A look through
  * `document.elementFromPoint`, told to `over` alone (`watch`): `enter` and `leave` stay the pointer's own doing, so
  * what takes the focus as the pointer comes onto it (a menu's row) does not take it from the keys as they scroll it
  * under a still mouse. Where the pointer is is known only from a mouse or a pen: a finger leaves none. The desktop
  * needs none of this: JavaFX looks again at every pulse.
  *
  * Only a change that can move what is under the pointer looks: one to what the pointer was over (or what holds it),
  * or to something whose box now holds the pointer. The changes of a frame are looked at once it is drawn, when the
  * page is laid out already, so neither reading their boxes nor the look makes the browser lay it out again; at most
  * one look a frame. A still pointer over a page whose changes are all elsewhere (an agent's progress moving every
  * frame) looks at nothing, where it hit-tested the page every frame, each test laying the page out first. */
private[render] object WebHover {
  private val Key = "everyuiOver"
  // the mouse's place on the page (CSS pixels from its top left), NaN while it is off it or unknown
  private var x = Double.NaN
  private var y = Double.NaN
  // what is told the mouse is over it, by the page or by a look
  private var lit = Set.empty[dom.Element]
  private var watching = false
  private var due = false
  // what changed since the last look (most frames, a handful), and whether more than are worth going through did
  private var changes = js.Array[dom.Element]()
  private var many = false
  private val Most = 64
  // the innermost element under the pointer at the last look (null for none, or none yet): what a change to it, or
  // to what holds it, may take from under the pointer
  private var leaf: dom.Element = null

  /** Tell `told` whether the mouse is over `el` as what is under it moves, beside the browser's own enter and leave. */
  def watch(el: dom.Element, told: Boolean => Unit): Unit = {
    val tell: js.Function1[Boolean, Unit] = on => told(on)
    el.asInstanceOf[js.Dynamic].updateDynamic(Key)(tell)
    el.addEventListener(WebFeatures.pointer("enter").get, (_: dom.Event) => lit += el)
    el.addEventListener(WebFeatures.pointer("leave").get, (_: dom.Event) => lit -= el)
    if (!watching) {
      watching = true
      val at: js.Function1[dom.PointerEvent, Unit] = e => {
        if (WebFeatures.finger(e)) { x = Double.NaN; y = Double.NaN }
        else { x = e.clientX; y = e.clientY }
        // (what is under it now is the page's own to say; the next change looks from there)
        leaf = null
      }
      val options = WebFeatures.listening(capture = true, passive = true)
      dom.document.addEventListener(WebFeatures.pointer("move").get, at, options)
      dom.document.addEventListener(WebFeatures.pointer("down").get, at, options)
      dom.document.addEventListener(WebFeatures.pointer("up").get, at, options)
      // off the page: nothing is under it
      dom.document.addEventListener(WebFeatures.pointer("out").get, (e: dom.PointerEvent) => if (e.relatedTarget == null) {
        x = Double.NaN
        y = Double.NaN
      }, options)
    }
  }

  /** `el` on the page moved, changed size, showed, hid, came or went: looked at once the frame is drawn, with the rest
    * of the frame's changes, and what is under the mouse looked at where any of them can have moved it. */
  def changed(el: dom.Element): Unit = if (watching && !x.isNaN) {
    if (!many) {
      if (changes.length >= Most) many = true else changes.push(el)
    }
    if (!due) {
      due = true
      // after the frame is drawn: the page is laid out then
      dom.window.requestAnimationFrame(_ => dom.window.setTimeout(() => look(), 0))
    }
  }

  private def look(): Unit = {
    due = false
    val seen = changes
    val all = many
    changes = js.Array[dom.Element]()
    many = false
    if (!x.isNaN && (all || leaf == null || seen.exists(moves))) {
      var under = Set.empty[dom.Element]
      var at: dom.Element = dom.document.elementFromPoint(x, y)
      leaf = at
      while (at != null) {
        if (!js.isUndefined(at.asInstanceOf[js.Dynamic].selectDynamic(Key))) under += at
        at = at.parentNode match {
          case p: dom.Element => p
          case _ => null
        }
      }
      val off = lit -- under
      val on = under -- lit
      lit = (lit -- off) ++ on
      off.foreach(tell(_, false))
      on.foreach(tell(_, true))
    }
  }

  // whether a change to `el` can have changed what is under the pointer: it held what the pointer was over (moved, hid
  // or went), or what was under it went with it, or its box holds the pointer now
  private def moves(el: dom.Element): Boolean =
    !WebFeatures.connected(leaf) || el.contains(leaf) || (WebFeatures.connected(el) && {
      val r = el.getBoundingClientRect()
      x >= r.left && x < r.right && y >= r.top && y < r.bottom
    })

  private def tell(el: dom.Element, over: Boolean): Unit =
    el.asInstanceOf[js.Dynamic].selectDynamic(Key).asInstanceOf[js.Function1[Boolean, Unit]](over)
}
