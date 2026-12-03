package everyui.app.screen

import reactify.*
import everyui.async.Task
import everyui.component.{Component, Container, ImageView}
import everyui.component.types.PositionType
import everyui.layout.LayoutPass

/** A screen with a container the size of its host, filled by `createUI` once, on its first showing. */
trait UIScreen extends Screen with PathActivation {
  /** The manager showing this screen; where its container goes. */
  def manager: ScreenManager
  /** This screen's own background image (a site-absolute path or a URL), in place of the theme's: a title's artwork, say. */
  val background: Var[Option[String]] = Var(None)
  /** Shown in place of `background` when that will not load: a picture addressed indirectly, say, which the server may
    * not have. */
  val backgroundFallback: Var[Option[String]] = Var(None)
  /** How the artwork behind it is treated while this screen is shown: where it sits, and the washes over it. Moving to
    * another screen blends one treatment into the next (`ScreenManager.washes`). */
  val treatment: Var[everyui.component.Treatment] = Var(everyui.component.Treatment.none)

  /** This screen's keys (`everyui.seam.Keys`): every screen's (`UIScreen.keys`) unless rebound, unbound or added to
    * here. Heard while the focus is on the screen and nothing it is on takes the key, after the focused component's own
    * and those of what it is in: a player screen's Play, a home screen's Back stepping out of a rail. No test of whether
    * it is the screen showing is needed, nor a hook taken off as it goes: a dialog over it has the focus, and another
    * screen is another container. The screen's `keymap`, by contrast, comes before the focused component. */
  lazy val keys: everyui.seam.Keys[UIScreen] = UIScreen.keys.derive()

  protected lazy val container: Container = {
    val c = new Container {
      // (but its Back, `screen.back`, which is heard last of all: `backKey`)
      override def keysFor(e: everyui.event.KeyEvent): Option[() => Unit] = keys.findAmong(e, UIScreen.this, UIScreen.notBack)
      override def keysListed: List[everyui.keymap.Command] = keys.listed(UIScreen.this)
    }
    c.position.`type` @= PositionType.Relative
    c
  }

  /** What `e` does as Back's last say on this screen (`UIScreen.back`, "screen.back"): back to the screen before, by
    * default, after the focused component, what it is in, the screen's other keys and the window's Back handlers have
    * all left it. */
  def backKey(e: everyui.event.KeyEvent): Option[() => Unit] = keys.findAmong(e, this, UIScreen.isBack)

  /** What the screen shows, whole: where the focus stops looking for what took the place of something gone (Focus). */
  def screenRoot: Component = container

  override protected def init(): Task[Unit] = {
    if (!built) {
      built = true
      unbuilt = (container :: parts.all.filterNot(_ eq container)).collect { case c: Container => c -> c.children() }
    }
    super.init().flatMap { _ =>
      container.size.width := manager.host.size.width
      container.size.height := manager.host.size.height
      // the whole UI laid out in one pass once it is built, rather than a container at a time as it is put together
      LayoutPass.batched(createUI())
    }
  }

  // whether it has been built, and each container made with the screen (its own among them) with the children it had
  // before its first build: a rebuild puts them back so, for the build to add to again
  private var built: Boolean = false
  private var unbuilt: List[(Container, Vector[Component])] = Nil

  /** Built afresh (`ScreenManager.rebuild`): what the last build made is taken apart, a slice a turn, and what the
    * screen made as it was constructed (its fields) is kept, put back as it was before the first build, and `init`
    * (and so `createUI`) runs again over it. A field given a lasting reaction by `createUI` (a `bind`, an `attach`)
    * would have it twice: such a part is better made in `createUI` itself. */
  override protected def rebuild(): Task[Unit] = {
    // (the marks are read by a container placing its children: nothing changes until they are cleared)
    container.listMark = true
    parts.all.foreach(_.listMark = true)
    // what was made with the screen out of what the build put it in, and what the build added to it, which goes: only
    // on this screen (what else was made on the turn the screen was, an app bar say, is not the screen's to change)
    val detached = parts.all.flatMap(k => k.parent().toList.collect {
      case p: Container if !p.listMark && shows(p) => p -> k
    })
    val mine = unbuilt.filter((c, _) => (c eq container) || shows(c))
    val gone = mine.flatMap((c, was) => c.children().toList.filter(child => !child.listMark && !was.exists(_ eq child)))
    container.listMark = false
    parts.all.foreach(_.listMark = false)
    detached.foreach((p, k) => p.children -= k)
    mine.foreach((c, was) => c.children @= was.filterNot(_.takenApart))
    if (gone.nonEmpty) Component.disposeGradually(gone, () => everyui.render.Platform.collect(), getClass.getSimpleName)
    init()
  }

  /** Whether `c` is on this screen: in its container, however deep. */
  private def shows(c: Component): Boolean = {
    var at = c.parent()
    while (at.nonEmpty && !(at.get eq container)) at = at.get.parent()
    at.nonEmpty
  }

  /** Showing a screen swaps its container into the host, in front of the backdrop and its washes when those share the
    * host. The screens taken out of it let their pictures go (`ImageView.showing`: kept while they fit in
    * `everyui.image.ImageBudget`, so going back to one finds them), and one shown again takes its own up. */
  override protected def activate(): Task[Unit] = {
    // awake again (`Activity`), what was written to it while it was left written out and laid out, before it shows
    everyui.component.Activity.hide(container, everyui.component.RestCause.Screen, false)
    // laid out before it is put on the screen: a screen built in a change of screen is laid out at the end of the change,
    // a turn after this, and a television drew it once in between, every part where it was made, at its corner
    everyui.layout.LayoutPass.settle()
    val was = manager.host.children()
    manager.host.children @= was.filter(c => (c eq manager.backdrop) || (c eq manager.washes)) :+ container
    val leaving = was.filter(c => !(c eq manager.backdrop) && !(c eq manager.washes))
    // each left lets its pictures go, and rests (`Activity`): what changes in it is drawn once, as it is shown again
    leaving.foreach(c => if (!(c eq container)) {
      ImageView.showing(c, false, passHidden = true)
      everyui.component.Activity.hide(c, everyui.component.RestCause.Screen, true)
    })
    if (shownBefore) ImageView.showing(container, true, passHidden = true)
    shownBefore = true
    super.activate()
  }
  // whether it has been shown before, and so may have let its pictures go as it was left
  private var shownBefore = false

  /** What has the focus when the screen activates. Every screen names one, so a remote always has somewhere to
    * start; returning to the screen with Back puts the focus back where it was instead. */
  // each component made while this screen is being made, for `dispose`: a field the screen holds but never shows
  // (an episode box on a film's page) is out of the container's reach, and bound to the theme it held the screen
  private val parts: ScreenParts = new ScreenParts
  Component.making @= Some(parts.adding)
  // its constructor's turn is over by the next
  everyui.render.Platform.later(() => Component.making @= None)

  /** Its container taken apart, and with it everything the screen built (Component.dispose), and what it made that
    * the container never held: a slice a turn (`Component.disposeGradually`), so a screen of thousands of components is
    * taken apart whole however long that takes, and then what it held is collected. */
  override protected def dispose(): Unit =
    Component.disposeGradually(container :: parts.take(), () => everyui.render.Platform.collect(), getClass.getSimpleName)

  def defaultFocus(): Component

  /** Whether the screen starts with the focus on `defaultFocus` where a pointer is used, though that is no field:
    * there a screen shown starts with nothing focused (nothing lit), unless the keys are moving the focus or it starts
    * at something typed into (`Focus.starts`). A remote's platform always starts there. */
  def startsFocused: Boolean = false

  def createUI(): Task[Unit]
}

object UIScreen {
  /** The id of a screen's Back: back to the screen before ("screen.back"). */
  val back: String = "screen.back"
  // a screen's Back, and the rest of its keys
  private[screen] val isBack: everyui.seam.KeyCommand[UIScreen] => Boolean = _.id == back
  private[screen] val notBack: everyui.seam.KeyCommand[UIScreen] => Boolean = _.id != back

  /** Every screen's keys (`everyui.seam.Keys`): an app's keys for all its screens, each screen's (`UIScreen.keys` on the
    * screen) following them. EveryUI's own is Back ("screen.back", by Back's names: `Chord.back`), which goes back to
    * the screen before where there is one, else passes on to the platform; it is heard last of all, after the window's
    * Back handlers (`Focus.onBack`, a dialog's), as the screen manager's Back always was. Unbound on a screen, Back there
    * is the platform's; rebound (to Escape as well), the screen goes back on those. */
  val keys: everyui.seam.Keys[UIScreen] = everyui.seam.Keys[UIScreen](
    new everyui.seam.KeyCommand[UIScreen](back, () => everyui.i18n.Words("keys.back"), everyui.keymap.Chord.back,
      s => if (s.manager.canGoBack) Some(() => { s.manager.back(); () }) else None))
}
