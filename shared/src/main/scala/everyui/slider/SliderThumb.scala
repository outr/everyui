package everyui.slider

import everyui.component.{Container, TextView}
import everyui.event.KeyEvent
import everyui.theme.{FocusLook, Theme}

/** Where a slider is set: a disc `SliderThumb.disc` across in `fill`, in the middle of a halo `SliderThumb.halo`
  * across, which lights as the pointer is over it, more while it `lit` (its slider has the focus) or has the focus
  * itself, with a ring of the accent round it then, and more again while it is `pressed`. Over it (beside it, on a
  * vertical slider), while `bubble` has words, the value in a label of the accent. Its box is the halo's; the slider
  * places it. `keyed` is what its keys do while it has the focus, where it takes the focus itself (a range's thumbs: their
  * slider's keys), and `keeps` any other key it keeps. */
class SliderThumb(fill: => everyui.Color, pressed: => Boolean, lit: => Boolean, enabled: => Boolean,
                  bubble: => Option[String], vertical: Boolean, keeps: KeyEvent => Boolean = _ => false,
                  keyed: KeyEvent => Option[() => Unit] = SliderThumb.unkeyed) extends Container {
  // its halo, disc and value label (`Theme.density`), read as it is made
  private val halo = Theme.density().of(SliderThumb.halo)
  private val disc = Theme.density().of(SliderThumb.disc)
  private val tipHeight = Theme.density().of(SliderThumb.tip)
  private val tipPad = Theme.density().of(8.0)
  private val tipGap = Theme.density().of(2.0)
  private val dot = new Container
  private val words = TextView.bound(bubble.getOrElse(""), Theme.typeScale().size(Theme.typeScale().small, 13.0),
    Theme.onAccent())
  private val tip = new Container

  size.width @= halo
  size.height @= halo
  radius @= halo / 2.0
  // its halo, stronger while lit or focused, then the app's focus look's fill where it gives one (`Theme.focusLook`)
  backgroundColor := {
    val rest = Theme.accent().withAlpha(
      if (!enabled) 0.0 else if (pressed) 0.24 else if (event.pointer.over()) 0.08 else 0.0)
    if (enabled && !pressed && (lit || focusShown()))
      FocusLook.groundOf(Theme.accent().withAlpha(SliderThumb.focusGlow), rest)
    else rest
  }
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => enabled && (lit || focusShown()),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (FocusLook.onEdge(this) && (enabled && (lit || focusShown()))) FocusLook.widthOf(2.0) else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => enabled && (lit || focusShown()))
  borderColor := FocusLook.ringOf(Theme.accent())

  dot.size.width @= disc
  dot.size.height @= disc
  dot.radius @= disc / 2.0
  dot.position.left @= (halo - disc) / 2.0
  dot.position.top @= (halo - disc) / 2.0
  dot.backgroundColor := fill
  dot.shadow @= Some(Theme.elevation().of(everyui.Shadow(0.0, 1.0, 2.0, everyui.Color.Black.withAlpha(0.3))))

  tip.size.width := math.max(tipHeight, words.size.width() + tipPad * 2.0)
  tip.size.height @= tipHeight
  tip.radius @= tipHeight / 2.0
  tip.backgroundColor := Theme.accent()
  tip.visible := bubble.nonEmpty
  if (vertical) {
    tip.position.left := -tip.size.width() - tipGap * 2.0
    tip.position.top @= (halo - tipHeight) / 2.0
  }
  else {
    tip.position.left := (halo - tip.size.width()) / 2.0
    tip.position.top @= -tipHeight - tipGap
  }
  words.position.left := (tip.size.width() - words.size.width()) / 2.0
  words.position.top := (tipHeight - words.size.height()) / 2.0
  tip.children += words
  children ++= List(dot, tip)
  // the tip stands out past the halo
  clipsToBox @= Some(false)

  override def keepsEvent(e: KeyEvent): Boolean = super.keepsEvent(e) || keeps(e)
  // its slider's keys, where it takes the focus itself (`keyed`)
  override def keysFor(e: KeyEvent): Option[() => Unit] = keyed(e)
  // (a press given straight to it: through the focus layer, a command runs where `keysFor` finds it)
  if (!(keyed eq SliderThumb.unkeyed)) event.key.down.attach(k => keysFor(k).foreach(f => f()))

  override def kind: String = "SliderThumb"
}

object SliderThumb {
  /** A thumb with no keys of its own: its slider has the focus. */
  val unkeyed: KeyEvent => Option[() => Unit] = _ => None
  // brighter on a remote's screen, where the ring is not drawn (a Roku's Rectangle has no edge) and the room is far
  private[slider] def focusGlow: Double = if (everyui.render.Platform.remoteNavigation()) 0.36 else 0.16
  /** How big the halo is, which is the thumb's box. */
  val halo: Double = 40.0
  /** How big the disc is. */
  val disc: Double = 20.0
  /** How tall the value's label is. */
  val tip: Double = 28.0
}
