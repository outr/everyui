package everyui.tooltip

import everyui.component.*
import everyui.component.types.WhiteSpace
import everyui.event.{Key, KeyEvent, Pointer}
import everyui.focus.Focus
import everyui.list.VirtualList
import everyui.menu.Menu
import everyui.render.Platform
import everyui.theme.Theme
import everyui.{Color, PlatformKind, Shadow, Window}
import reactify.*

/** The one host of every tip: beside a component for as long as the pointer rests on it or the focus is drawn on it
  * (`Component.focusShown`: the keys brought it there), or once a finger is held on it: words, or anything the app
  * makes (`Component.tipView`, a `RichTip`, a key's chord beside its name, a preview). It comes after `delay` seconds,
  * so a pointer passing over does not raise it, and goes as the pointer leaves, presses, the focus moves on, Escape is
  * pressed, what it is in scrolls, or what it belongs to is taken apart. It sits under the component (what shows of
  * it, where a list or a scroll cuts it), centred on it, or over it where under has no room (`TipContext.side`), never
  * off the screen, its content no wider than `maxWidth`, on the theme's raised surface with its edge and a shadow. One
  * shows at a time, and it never takes the focus; while it shows, no plain tip of the platform's does
  * (`Gestures.plainTips`: Qt's, JavaFX's). One not interactive never takes the pointer either, which goes on to what
  * is under it; it closes as the pointer comes onto another component, as its window loses the system's focus and as
  * its component, or what it is in, is hidden.
  *
  * A finger's tap is never taken for a tip: a finger held on the component opens it at once (where that opens no menu
  * of the app's), and it goes `held` seconds later, or, where it is interactive, at the next press outside it. An
  * interactive tip (`Component.tipInteractive`) stays open as the pointer moves from the component into it, within
  * `grace` seconds, and what is in it can be clicked and focused; it closes itself through `TipContext.close`.
  *
  * In a menu (`MenuItem.tip`), Escape and Back stay the menu's: they close it, and the tip with it. A list asks for its
  * rows' tips itself (`askFor` for words, `askView` for a row's own view, which wins over its words).
  *
  * On a platform driven by a remote it shows for the focus only where the app asks (`onFocus`): there the focus moves
  * with every press, and a tip following it would cover the next thing along. Where the app's own view cannot be drawn
  * (a Roku, an Apple TV: `drawsViews`), a `tipView`'s place is taken by the words of the component's `tooltip`.
  *
  * {{{
  *   Tooltip(saveButton, "Save (" + Chord("S", primary = true).label + ")")
  *   tile.tipView @= Some(tip => RichTip("Sigil", lines = List(RichTipLine(MaterialIcon.Mail, "5 unread"))))
  * }}} */
object Tooltip {
  /** How long the pointer rests, or the focus stays, before a tip shows, in seconds. */
  val delay: Var[Double] = Var(0.6)
  /** Whether the focus shows a tip as well as the pointer: not where a remote moves the focus, unless an app says. */
  val onFocus: Var[Boolean] = Var(!Platform.remoteNavigation())
  /** How wide words in a tip wrap at. */
  val widest: Var[Double] = Var(320.0)
  /** How wide a tip's content may be: a `RichTip` lays itself out within it, and what is wider is cut to it. */
  val maxWidth: Var[Double] = Var(360.0)
  /** How long the pointer has, leaving an interactive tip's component or the tip, to come onto the other, in seconds. */
  val grace: Var[Double] = Var(0.35)
  /** How long a tip a finger held up stays, in seconds, as Android's own does. */
  val held: Double = 2.5

  /** Whether the app's own tip views are drawn here: not on a Roku or an Apple TV, where a `tipView` shows the words of
    * its component's `tooltip` instead. */
  def drawsViews: Boolean = {
    val kind = Platform.kind
    kind != PlatformKind.Roku && kind != PlatformKind.TvOS && kind != PlatformKind.IOS
  }

  // what is showing (its component and its plate), its context, what undoes its hooks (Escape, the scrolls, a press
  // outside), and whose is to come: each window's own (`TipSlot`), `target`'s, or the window acting's
  private def slot(target: Component): TipSlot = target.window.tips
  private def here: TipSlot = Window.current.tips

  /** `target`'s tip, the words `text` says as it shows. */
  def apply(target: Component, text: => String): Unit = rich(target)(() => words(text))

  /** `target`'s tip, made by `make` each time it shows. */
  def rich(target: Component)(make: () => Component): Unit = listen(target, _ => Some(make()), () => false)

  /** `target`'s tip, the words `text` gives as it shows, and none while it gives None. */
  private[everyui] def maybe(target: Component)(text: () => Option[String]): Unit =
    listen(target, _ => text().map(words), () => false)

  /** `target`'s own tip (`Component.tipView`) shown as its pointer, its focus and a finger held on it ask: told once,
    * as its view is first set. */
  private[everyui] def watch(target: Component): Unit = listen(target, own(target), () => target.tipInteractive())

  /** `target`'s own tip (`Component.tipView`, or its `tooltip`'s words) shown now, without waiting, where it is on the
    * screen: for an app's own gesture, and a check. */
  def open(target: Component): Unit = {
    val s = slot(target)
    s.asked += 1
    s.pending = None
    show(target, own(target), target.tipInteractive(), finger = false)
  }

  // the view `target` makes for its tip, or its words where views are not drawn here
  private def own(target: Component)(tip: TipContext): Option[Component] =
    if (drawsViews) target.tipView().map(_(tip))
    else Some(target.tooltip()).filter(_.nonEmpty).map(words)

  private def listen(target: Component, make: TipContext => Option[Component], open: () => Boolean): Unit = {
    val over = target.event.pointer.over   // following the pointer from now, before the focus asks
    // (a finger coming onto it is a tap, not a pointer resting: a finger held shows its tip)
    target.event.pointer.enter.attach { e =>
      if (!e.finger) {
        passedFrom(target)
        ask(target, make, open)
      }
    }
    // (a finger lifted leaves it too, on the web: a tip it held up stays its while)
    target.event.pointer.leave.attach { e =>
      if (!e.finger) {
        if (open() && slot(target).showing.exists(_._1 eq target)) linger(target) else hideFor(target)
      }
    }
    target.event.pointer.down.attach(_ => hideFor(target))
    // a finger held, where nothing put a menu up for it (this, or what it is in, as the press climbs)
    target.event.pointer.held.attach { e =>
      if (e.finger) {
        val dialogs = Modal.opened
        // (not again where what it is in opened it for the same hold: a list for its row)
        Platform.later(() => if (Modal.opened == dialogs && !Pointer.menuAnswered && !slot(target).showing.exists(_._1 eq target)) {
          val s = slot(target)
          s.asked += 1
          s.pending = None
          show(target, make, open(), finger = true)
        })
      }
    }
    // the focus drawn, not merely there: a button a click or a screen focused raises no tip, a key arriving at it does
    target.focusShown.attach { on =>
      if (on && onFocus() && !over()) ask(target, make, open)
      else if (!on && !over() && !focusInTip(slot(target))) hideFor(target)
    }
    target.onDispose(() => hideFor(target))
  }

  /** `target`'s tip asked for by what owns it rather than by its own pointer and focus (a list's row as the pointer or
    * the cursor rests on it): the words `text` gives, read as it shows, and nothing shown where they are None by then.
    * After `delay`, or at once with `now` (a finger held on it, which has waited already). */
  def askFor(target: Component, text: () => Option[String], now: Boolean = false): Unit = {
    val s = slot(target)
    s.asked += 1
    val mine = s.asked
    s.pending = Some(target)
    val make = (_: TipContext) => text().map(words)
    if (now) showIf(target, make, () => false, mine)
    else Platform.after(delay(), () => showIf(target, make, () => false, mine))
  }

  /** `target`'s own tip (`Component.tipView`) asked for by what owns it rather than by its own pointer and focus (a
    * list's row under its cursor): after `delay`, or at once with `finger`, a finger held on it, which has waited
    * already, and then for `held` seconds, or, where it is interactive, until a press outside it. */
  def askView(target: Component, finger: Boolean = false): Unit = {
    val s = slot(target)
    s.asked += 1
    val mine = s.asked
    if (finger) {
      s.pending = None
      show(target, own(target), target.tipInteractive(), finger = true)
    }
    else {
      s.pending = Some(target)
      Platform.after(delay(), () => showIf(target, own(target), () => target.tipInteractive(), mine))
    }
  }

  /** The tip showing, taken away, and any still to come, whoever's, in every window. */
  def hide(): Unit = Window.all.foreach { w =>
    if (w.rooted) {
      val s = w.tips
      s.asked += 1
      s.pending = None
      drop(s)
    }
  }

  /** Whether a tip is showing in the window acting, and for what. */
  def shownFor: Option[Component] = here.showing.map(_._1)

  /** The tip showing in the window acting: its plate, its content inside it. */
  def plate: Option[Container] = here.showing.map(_._2)

  /** `target`'s tip taken away, the one showing or the one still to come for it, where it is `target`'s; another's,
    * showing or to come, is left as it is (a paragraph taken apart as a reply streams calls off none but its own). */
  def hideFor(target: Component): Unit = {
    val s = slot(target)
    if (s.pending.exists(_ eq target)) {
      s.asked += 1
      s.pending = None
    }
    if (s.showing.exists(_._1 eq target)) drop(s)
  }

  /** Whether a tip is still to come in the window acting, and for what. */
  def pendingFor: Option[Component] = here.pending

  private def ask(target: Component, make: TipContext => Option[Component], open: () => Boolean): Unit = {
    val s = slot(target)
    s.asked += 1
    val mine = s.asked
    s.pending = Some(target)
    Platform.after(delay(), () => showIf(target, make, open, mine))
  }

  private def showIf(target: Component, make: TipContext => Option[Component], open: () => Boolean, mine: Int): Unit =
    if (mine == slot(target).asked) {
      slot(target).pending = None
      show(target, make, open(), finger = false)
    }

  // whether what has the focus is in the tip showing (an interactive one's link, clicked)
  private def focusInTip(in: TipSlot): Boolean =
    in.showing.exists(s => s._2.window.focus.focused().exists(f => Focus.within(f, s._2)))

  // the pointer come onto `target`: another's tip closed at once where the pointer is on neither that one nor its tip
  // (its own leave may not come: the tip lay over `target`, or the pointer jumped), so two never show, nor a stale one
  private def passedFrom(target: Component): Unit = {
    val in = slot(target)
    in.showing.foreach { s =>
      if (!(s._1 eq target) && !s._1.event.pointer.over() && !s._2.event.pointer.over()) {
        in.asked += 1
        in.pending = None
        drop(in)
      }
    }
  }

  // the pointer gone off an interactive tip's component, or off the tip: closed unless it is on the other by `grace`
  private def linger(target: Component): Unit = {
    val in = slot(target)
    in.leaving += 1
    val mine = in.leaving
    Platform.after(grace(), () => if (mine == in.leaving) in.showing.foreach { s =>
      if ((s._1 eq target) && !s._2.event.pointer.over() && !target.event.pointer.over() && !focusInTip(in)) drop(in)
    })
  }

  // the tip showing taken away for good: off the screen, and taken apart, as nothing shows it again
  private def drop(in: TipSlot): Unit = {
    val undo = in.unhooks
    in.unhooks = Nil
    undo.foreach(f => f())
    val had = in.showing.nonEmpty
    in.showing.foreach { s =>
      in.root.children -= s._2
      s._2.dispose()
    }
    in.showing = None
    in.context = None
    // (the platform's own plain tips let be again, where no window draws a tip)
    if (had) everyui.render.Gestures.plainTips(Window.all.exists(w => w.rooted && w.tips.showing.nonEmpty))
  }

  private def show(target: Component, make: TipContext => Option[Component], open: Boolean, finger: Boolean): Unit =
    if (Focus.showing(target)) {
      val in = slot(target)
      drop(in)
      val tip = new TipContext(target, maxWidth(), t => if (in.context.exists(_ eq t)) {
        in.asked += 1
        in.pending = None
        drop(in)
      })
      make(tip).foreach(content => put(target, content, tip, open, finger))
    }

  private def put(target: Component, content: Component, tip: TipContext, open: Boolean, finger: Boolean): Unit = {
    // in the window `target` is in, which keeps it
    val in = slot(target)
    val root = target.window.root
    in.root = root
    // the room round its content (`Theme.density`), read as it is made
    val padX = Theme.density().of(10.0)
    val padY = Theme.density().of(6.0)
    val plate = new Container {
      size.width := math.min(content.size.width(), maxWidth()) + padX * 2.0
      size.height := content.size.height() + padY * 2.0
      backgroundColor := Theme.raised()
      borderWidth @= 1.0
      borderColor := Theme.border()
      radius @= Theme.shape().corner(Theme.shape().overlay, 6.0)
      shadow @= Some(Theme.elevation().of(Shadow(0.0, 3.0, 12.0, Color.Black.withAlpha(0.4))))
      content.position.left @= padX
      content.position.top @= padY
      children += content
    }
    val place = () => placed(target, plate, tip, root)
    place()
    plate.size.width.attach(_ => place())
    plate.size.height.attach(_ => place())
    plate.follow(root.size.width, (_: Double) => place())
    plate.follow(root.size.height, (_: Double) => place())
    in.showing = Some((target, plate))
    in.context = Some(tip)
    // the only tip over it: the platform's own plain ones held back meanwhile (its children's, a neighbour's still up)
    everyui.render.Gestures.plainTips(true)
    // one that is not interactive never has the pointer, which goes on to what is under it (the next of a rail's items,
    // which a tip under one lies over)
    if (!open) everyui.render.Gestures.passThrough(plate.node)
    // it closes as its window loses the system's focus, and as it or anything it is in is hidden or
    // scrolled out of view
    val blurred = target.window.focused.attach(f => if (!f) hideFor(target))
    in.unhooks = (() => target.window.focused.reactions -= blurred) :: in.unhooks
    var shownIn: Option[Component] = Some(target)
    while (shownIn.nonEmpty) {
      val c = shownIn.get
      val hidden = c.showingNow.attach(v => if (!v) hideFor(target))
      in.unhooks = (() => c.showingNow.reactions -= hidden) :: in.unhooks
      shownIn = c.parent()
    }
    // a press outside an interactive tip a finger opened closes it, and is the tip's: a tap meant nothing else
    if (open && finger) {
      val outside = new Container {
        size.width := root.size.width()
        size.height := root.size.height()
      }
      outside.event.pointer.down.attach(_ => hideFor(target))
      root.children += outside
      in.unhooks = (() => {
        root.children -= outside
        outside.dispose()
      }) :: in.unhooks
    }
    root.children += plate
    if (open) {
      plate.event.pointer.over   // (followed from now, for `linger`)
      plate.event.pointer.leave.attach(_ => linger(target))
    }
    else if (finger) {
      Platform.after(held, () => if (in.showing.exists(_._2 eq plate)) hideFor(target))
    }
    // what it is in scrolling closes it
    var inMenu = false
    var at = target.parent()
    while (at.nonEmpty) {
      at.get match {
        case s: ScrollContainer => in.unhooks = closing(s.offset, target) :: in.unhooks
        case l: VirtualList[?] => in.unhooks = closing(l.offset, target) :: in.unhooks
        case _: Menu => inMenu = true
        case _ => ()
      }
      at = at.get.parent()
    }
    // so do Escape, before a dialog under it, and Back, where a finger or the pointer's way into it opened it; in a
    // menu the key is still the menu's, which closes, and the tip with it
    val back = (e: KeyEvent) => (e.key == Key.Escape || (e.key == Key.Back && (open || finger))) && {
      hideFor(target)
      !inMenu
    }
    in.unhooks = target.window.focus.onBackEvent(back) :: in.unhooks
  }

  // `target`'s tip closed as `offset` moves, until undone
  private def closing(offset: Var[Double], target: Component): () => Unit = {
    val reaction = offset.attach(_ => hideFor(target))
    () => offset.reactions -= reaction
  }

  // the plate under its component, centred on it, or over it where under has less room than it needs and over has
  // more, never off the screen
  private def placed(target: Component, plate: Container, tip: TipContext, root: everyui.WindowRoot): Unit = {
    val left = target.absoluteLeft
    // the part of it in view: a row half past the foot of its list has its tip under what shows of it
    var top = target.absoluteTop
    var bottom = top + target.size.height()
    var at = target.parent()
    while (at.nonEmpty) {
      at.get match {
        case c @ (_: ScrollContainer | _: VirtualList[?]) =>
          val (from, to) = (math.max(top, c.absoluteTop), math.min(bottom, c.absoluteTop + c.size.height()))
          if (from < to) {
            top = from
            bottom = to
          }
        case _ => ()
      }
      at = at.get.parent()
    }
    val width = plate.size.width()
    val height = plate.size.height()
    // the least room to the screen's edges, and the gap to its component (`Theme.density`)
    val edge = Theme.density().of(8.0)
    val gap = Theme.density().of(6.0)
    plate.position.left @= math.max(edge, math.min(left + (target.size.width() - width) / 2.0,
      root.size.width() - width - edge))
    val under = bottom + gap
    val roomUnder = root.size.height() - edge - under
    val roomOver = top - gap - edge
    val side = if (height <= roomUnder || roomUnder >= roomOver) TipSide.Below else TipSide.Above
    plate.position.top @= (
      if (side == TipSide.Below) math.max(edge, math.min(under, root.size.height() - edge - height))
      else math.max(edge, top - height - gap))
    if (tip.side() != side) tip.side @= side
  }

  /** Words as a tip: small, wrapping past `widest`, a path after its slashes where it can and a word longer than that
    * where it must. */
  private def words(text: String): Component = {
    val points = Theme.typeScale().size(Theme.typeScale().small, 12.5)
    val line = new TextView {
      font.size @= points
      color := Theme.text()
      content @= text
    }
    if (line.size.width() <= widest()) line
    else {
      line.dispose()
      new TextView {
        whiteSpace @= WhiteSpace.Normal
        wrapAnywhere @= true
        size.width @= widest()
        font.size @= points
        color := Theme.text()
        content @= text.replace("/", "/​")
      }
    }
  }
}
