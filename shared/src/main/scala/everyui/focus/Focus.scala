package everyui.focus

import everyui.Window
import everyui.component.{Component, Container, ScrollContainer}
import everyui.event.{Key, KeyEvent, Keys, PointerEvent, PointerKind}
import everyui.render.Platform
import reactify.*


/** Which component has the focus, and how the keys reach it — the same navigation for a remote, a keyboard and a TV
  * browser, in one place rather than one per platform or per screen.
  *
  * A key that runs a command (`everyui.keymap.Keymap`) is taken before anything else. Every other key goes to the
  * focused component first, unless it types: a character, a space or Backspace where the focus is in something that
  * takes typing (`Container.typeInto`: a field with no platform field under it, an app's own keyboard) goes there. Enter
  * clicks it; Tab moves the focus on in tree order, Shift+Tab back; Back goes to the newest back handler (`onBack`: an
  * open dialog, then the screen history). An arrow with no modifier but Shift is answered by the layouts (with Alt,
  * Ctrl or Meta held it is the platform's, Back and Forward in a browser, unless a chord claims it):
  * from the focused component up through its containers, the first whose layout has a neighbour that way (a row's next
  * item, a column's next line, the next row of a flow) takes the focus there. Nothing is found by where things are on the
  * screen: a move is always one somebody decided, by a layout's order or by what a container states, never whatever
  * happens to sit nearest (which changes with the layout, and on a remote reads as random). A container without a
  * layout moves nothing by itself. A container can also state where an arrow leaving it goes (`Container.exitFocus`) or that it stops
  * there (`Container.stopFocus`), and where an arrow arriving from outside it lands (`Container.entryFocus`: the
  * selected tab, the card last left), however the arrow found its way in; an arrow nothing answers leaves the focus
  * where it is. So there is no zone to wire by hand, and no way for a key to be swallowed by a container that runs
  * the other way.
  *
  * The candidates are the focusable components under `ui` (or under an open dialog: `scope`) at the time of the key,
  * nothing hidden among them ([[navigable]]), found by walking the tree: no registry, so a list rebuilt under the focus
  * needs no bookkeeping. A container arrived at is entered at its stated entry, else the part of it that last had the
  * focus, else its first. The focused component taken off the screen (a card gone from a row read again, a list built
  * over, a dialog's sheet) hands the focus to what took its place ([[successor]]); with nothing to take it, or nothing
  * focused, it goes to the screen's `defaultFocus` ([[home]]), or a dialog's first; and with nothing there to take it
  * yet (results still loading), it is held on the screen itself, which takes no focus, until something can
  * ([[onHolder]]).
  *
  * A coach mark holds the focus in one part of the screen ([[confine]]): the arrows move only among what is in it,
  * and from outside it they land in it; and it can hold back OK, a click and a tap, or OK held and a long press, so
  * the viewer does just what its note says. A dialog put up over it has the focus while it is up.
  *
  * There are two models of the focus, one for each way of moving it. Where a remote moves it
  * (`Platform.remoteNavigation()`), all of the above holds as said: something always has the focus, it is always
  * drawn, a click focuses what it lands on, and a screen starts at its `defaultFocus`. Everywhere else a pointer moves
  * it as much as the keys do, and it behaves as it does on a web page. A click focuses only what is typed into or
  * worked by the keys (`Component.clickFocus`: a field, an editor, a list, a table), and otherwise lets the focus go
  * ([[clicked]]), as a press nothing took on what has no focus does ([[pointerUp]]). The focus is drawn only while the
  * keys are moving it ([[visible]], the browser's `:focus-visible`: `Component.focusShown`). A screen starts with
  * nothing focused unless it starts at a field ([[starts]]), and a focus put back (a screen returned to, a dialog
  * closed) is put back only where it was ([[restores]]). The focus taken off the screen goes nowhere, and with nothing
  * focused an arrow is left to the page; while the keys are moving the focus, it moves on and arrows start it, as on a
  * remote.
  *
  * Each window has its own (`Window`, `WindowFocus`): what has the focus, the dialog it is kept in, the regions it is
  * confined to and the Back handlers are a window's, and what is here is the window acting's (`Window.current`), but
  * for what is the app's once: `activity`, `remotePointer`, `settled` and the looks. A key goes to the window it came to. */
object Focus {
  /** What has the focus in the window acting. */
  def focused: Var[Option[Component]] = Window.current.focus.focused
  /** Where the focus may go in the window acting: under its root, or under an open dialog alone. */
  def scope: Var[Option[Component]] = Window.current.focus.scope
  /** Where the focus goes when it has nowhere else: the showing screen's `defaultFocus`, as the screen manager says. */
  def home: Var[() => Option[Component]] = Window.current.focus.home
  /** The showing screen's own container, as the screen manager says (`WindowFocus.page`). */
  def page: Var[() => Option[Component]] = Window.current.focus.page
  /** How many times the app has been used — a key pressed, a pointer put down, moved or scrolled: what an app watches
    * to know somebody is there (a screensaver's idle time). */
  val activity: Var[Long] = Var(0L)
  /** Whether a remote's pointer is showing (LG's Magic Remote, `PlatformKinds.pointerRemote`), as the platform says:
    * while it shows, what it comes onto takes the focus, as a press of OK on it would; hidden, the focus stays where
    * the pointer left it, drawn, and the arrows go on from there. */
  val remotePointer: Var[Boolean] = Var(false)

  /** Somebody used the app just now. */
  def used(): Unit = {
    activity @= activity() + 1L
    everyui.task.Frames.wake()
  }
  /** Whether the keys are moving the focus in the window acting (`WindowFocus.visible`). */
  def visible: Var[Boolean] = Window.current.focus.visible

  // whether the platform's keys are heard
  private var listening = false

  /** Take the platform's keys, once for the app: each goes to the window it came to (`Window.current`). Called as the
    * first window's root is made, since the Roku compiler runs no statement in an object's body. */
  def listen(): Unit = if (!listening) {
    listening = true
    // a key whose handling throws is told as that key's, on what had the focus, and taken (Errors.guard)
    Platform.onKey((name, pressed) => everyui.error.Errors.guard(
      "key " + name + (if (pressed) " down" else " up") + focused().map(c => " on " + named(c)).getOrElse(""), true)(
      key(name, pressed)))
  }

  /** The focus come to rest on a component: told on a turn of its own after it moved there, once however many moves
    * came in the same turn (an arrow held, a list built over), and only where it is still there. For work that need
    * not happen as the focus moves, and on a Roku must not (its stack has little room): a card's preview, a backdrop
    * following the card, a row read out.
    * {{{
    *   Focus.settled.attach(c => backdrop.show(art(c)))
    * }}} */
  val settled: everyui.seam.Signal[Component] = new everyui.seam.Signal[Component]


  /** `c`, marked as drawing its focus in a way of its own (on `focused`, or in a part of it), so no ring is drawn
    * round it for it (`ring`). */
  def ownRing[C <: Component](c: C): C = {
    c.drawsOwnFocus = true
    c
  }

  // a ring in the accent round what the keys focus, where it draws none of its own: an app's own component that
  // never asked whether its focus is shown (`focusShown`) and is not marked as drawing it (`ownRing`); EveryUI's own
  // kinds draw theirs. Where a remote moves the focus, the app draws it (a TV's screens are made for it). Its colour,
  // width and how far out it sits are the app's focus look's (`Theme.focusLook`), else the platform's own.
  private[focus] def ring(c: Component, on: Boolean): Unit =
    if (!Platform.remoteNavigation() && !c.showsFocus && !c.drawsOwnFocus && !c.takesTyping && Component.appMade(c)) {
      val look = everyui.theme.Theme.focusLook()
      c.node.setFocusRing(if (on) everyui.theme.FocusLook.ringOf(everyui.theme.Theme.accent()).toHex else "",
        c.radius(), look.ringWidth.getOrElse(-1.0), look.ringOffset.getOrElse(-1.0))
    }

  /** `c` drawn focused in the app's focus look (`Theme.focusLook`), on every platform (a television's too) and
    * whether or not it reads its own focus: where its focus is lit as the app's lighting says (`Theme.lighting`; by
    * default where the keys moved it, or a remote), `on` (`c` itself, or a part of it: a card's picture) is ringed on
    * its edge in the look's ring (`own`, the accent, where the look gives none, as wide as the look says, else 2.5) and
    * filled in the look's fill where it gives one and `fills`, else left on `ground`. For an app's own component that
    * would otherwise draw its focus by hand: the platform's ring (`ring`) is not drawn round it as well.
    *
    * `over` rings it over what it holds rather than on its edge, under a picture that fills it (a layer of its own,
    * its size and corner, kept the last thing in it, the pointer going through it), the fill still under what it
    * holds. Where the look gives a `glow`, `c` glows in it while ringed (`glows` false: never, a portrait whose name
    * lights instead); `rings` false draws the fill alone (a row of a menu), without a ring or a glow. `grow` (else the
    * look's) draws `c` that much larger while lit, never on a Roku (it resamples what it drew, blurring it). The look's
    * glow and grow are read as `c` is decorated.
    * {{{
    *   Focus.decorate(card)                                          // the card ringed
    *   Focus.decorate(card, Some(card.poster))                       // its poster ringed
    *   Focus.decorate(pill, own = () => Theme.text(), ground = () => Theme.accent())   // on the accent, ringed in words
    *   Focus.decorate(tile, over = true, grow = Some(1.15))          // ringed over its picture, grown, glowing
    * }}} */
  def decorate[C <: Component](c: C, on: Option[Component] = None, own: () => everyui.Color = () =>
    everyui.theme.Theme.accent(), ground: () => everyui.Color = () => everyui.Color.Clear, rings: Boolean = true,
    glows: Boolean = true, grow: Option[Double] = None, over: Boolean = false): C = {
    c.drawsOwnFocus = true
    val lit = () => everyui.theme.Theme.lighting().litOn(c)
    // what is ringed, and filled: `c` itself ringed over what it holds, or the part asked for
    val held = if (over) c else on.getOrElse(c)
    // ringed outside it, where the look sets the ring off (`FocusLook.ringOffset`), else on its edge, or over what it
    // holds on a layer of its own
    if (rings && everyui.theme.FocusLook.offset) held match {
      case box: Container => everyui.theme.FocusLook.ringOutside(box, lit,
        () => everyui.theme.FocusLook.ringOf(own()), () => everyui.theme.FocusLook.widthOf(2.5))
      case _ => ()
    }
    val outside = !everyui.theme.FocusLook.onEdge(held)
    if (rings && !outside) {
      val part = if (over) c match {
        case box: Container => edge(box)
        case _ => c
      } else held
      part.borderColor := everyui.theme.FocusLook.ringOf(own())
      part.borderWidth := (if (lit()) everyui.theme.FocusLook.widthOf(2.5) else 0.0)
    }
    if (rings && glows && everyui.theme.FocusLook.glowing) everyui.theme.FocusLook.glow(held, lit)
    // the fill on what is ringed, or, ringed over what it holds, under it
    held.backgroundColor := {
      val look = everyui.theme.Theme.focusLook()
      if (look.fills && look.fill.nonEmpty && lit()) look.fill.get else ground()
    }
    val grown = grow.orElse(everyui.theme.Theme.focusLook().grow).getOrElse(1.0)
    if (grown != 1.0 && Platform.kind != everyui.PlatformKind.Roku) c.scale := (if (lit()) grown else 1.0)
    c
  }

  // a layer over what `box` holds, its size and corner, the pointer going through it, kept the last thing in it: what
  // `decorate` rings `over` what it holds
  private def edge(box: Container): Container = {
    val layer = new Container
    layer.size.width := box.size.width()
    layer.size.height := box.size.height()
    layer.radius := box.radius()
    everyui.render.Gestures.passThrough(layer.node)
    box.children += layer
    box.children.attach(held => if (held.nonEmpty && !(held.last eq layer) && held.exists(_ eq layer))
      box.children @= held.filterNot(_ eq layer) :+ layer)
    layer
  }


  /** Whether a click on `c` gives it the focus: wherever a remote moves the focus, and elsewhere where `c` takes it
    * from a click (`Component.clickFocus`). */
  def clickFocuses(c: Component): Boolean = Platform.remoteNavigation() || c.clickFocus()

  /** A pointer went down in the window acting (`PointerEvents`, once for each component it climbs through). */
  private[everyui] def pointerDown(e: PointerEvent): Unit = Window.current.focus.pointerDown(e)
  /** The pointer let go in the window acting (`WindowFocus.pointerUp`). */
  private[everyui] def pointerUp(): Unit = Window.current.focus.pointerUp()
  /** A click landed on `c` (`WindowFocus.clicked`). */
  private[everyui] def clicked(c: Component, takes: Boolean): Unit = c.window.focus.clicked(c, takes)
  /** A press a drag took (`WindowFocus.dragging`). */
  private[everyui] def dragging(): Unit = Window.current.focus.dragging()
  /** Whether the focus is put back where it was in the window acting (`WindowFocus.restores`). */
  def restores: Boolean = Window.current.focus.restores
  /** Whether a screen shown starts with the focus on `c` (`WindowFocus.starts`). */
  def starts(c: Component, always: Boolean): Boolean = c.window.focus.starts(c, always)

  /** Whether a picker or a search put up now starts with the focus in its field, to be typed into at once: wherever a
    * remote moves the focus, and where a fine pointer is at hand, unless a finger put it up (a touch laptop's tap). On a
    * phone it starts on what is to be chosen from, and the keyboard comes up only once the field is tapped, as a native
    * switcher's does. */
  def typesFirst: Boolean =
    Platform.remoteNavigation() || (Platform.pointerSupport() && !everyui.event.Pointer.byFinger)


  /** The open dialog the focus is kept inside in the window acting (`WindowFocus.dialog`). */
  def dialog(): Option[Component] = Window.current.focus.dialog()
  /** Where the focus may go now in the window acting (`WindowFocus.area`). */
  def area(): Component = Window.current.focus.area()
  /** Hold the focus in `region` until the returned function is called, in the region's window (`WindowFocus.confine`). */
  def confine(region: Component, presses: Boolean = true, holds: Boolean = true,
              arrows: Boolean = true): () => Unit = region.window.focus.confine(region, presses, holds, arrows)
  /** Every confinement let go, in every window: a spec's, as it ends. */
  private[everyui] def unconfine(): Unit = Window.all.foreach(w => if (w.rooted) w.focus.unconfine())
  /** Whether the focus may be put on `c`, in its window (`WindowFocus.admits`). */
  def admits(c: Component): Boolean = c.window.focus.admits(c)
  /** Whether a pointer's `kind` at `c` is heard, in its window (`WindowFocus.hears`). */
  def hears(c: Component, kind: PointerKind): Boolean = c.window.focus.hears(c, kind)
  /** The part of the screen `c` is in (`WindowFocus.layer`). */
  def layer(c: Component): Component = c.window.focus.layer(c)
  /** Something was taken off the screen: in every window, a focus on it moves on (`WindowFocus.offScreen`). */
  def offScreen(): Unit = {
    Window.all.foreach(w => if (w.rooted) w.focus.offScreen())
    everyui.event.FocusMoves.offScreen()
  }
  /** Something was put on the screen (`WindowFocus.placed`), in every window. */
  private[everyui] def placed(): Unit = Window.all.foreach(w => if (w.rooted) w.focus.placed())
  /** The platform's focus left `c` for nothing (`WindowFocus.dropped`). */
  def dropped(c: Component): Unit = c.window.focus.dropped(c)
  /** The focus back on `to` (`WindowFocus.restore`), in its window. */
  def restore(to: Option[Component]): Unit = to.fold(Window.current)(_.window).focus.restore(to)
  /** What the focus goes to when `gone` has left the screen with it (`WindowFocus.successor`). */
  def successor(gone: Component): Option[Component] = Window.current.focus.successor(gone)
  /** Where the focus lands in `box` by its own say (`WindowFocus.entryOf`). */
  def entryOf(box: Container): Option[Component] = box.window.focus.entryOf(box)
  /** Whether the focus can be moved onto `c` now: it takes the focus, it is in a window, and neither it nor anything
    * it is in is hidden. */
  def navigable(c: Component): Boolean = c.focusable() && unhidden(c) && showing(c)
  /** Back (or Escape) handled before anything registered earlier, in the window acting (`WindowFocus.onBack`). */
  def onBack(handler: Key => Boolean): () => Unit = Window.current.focus.onBack(handler)
  /** A key the focused component did not take, in the window acting (`WindowFocus.onKey`). */
  def onKey(handler: Key => Boolean): () => Unit = Window.current.focus.onKey(handler)
  /** `onBack` with the whole press, the modifiers held with it (`WindowFocus.onBackEvent`). */
  def onBackEvent(handler: everyui.event.KeyEvent => Boolean): () => Unit = Window.current.focus.onBackEvent(handler)
  /** `onKey` with the whole press, the modifiers held with it (`WindowFocus.onKeyEvent`). */
  def onKeyEvent(handler: everyui.event.KeyEvent => Boolean): () => Unit = Window.current.focus.onKeyEvent(handler)
  /** A key by the web's name, pressed or released, to the window acting (`WindowFocus.key`). */
  def key(name: String, pressed: Boolean): Boolean = Window.current.focus.key(name, pressed)
  /** Whether the key being handled brought the focus into sight (`WindowFocus.revealing`). */
  def revealing: Boolean = Window.current.focus.revealing
  /** A key an embed had and gives back (`WindowFocus.handBack`). */
  def handBack(name: String, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false,
               shift: Boolean = false): Boolean = Window.current.focus.handBack(name, ctrl, meta, alt, shift)
  /** Move the focus an arrow's way in the window acting (`WindowFocus.move`). */
  def move(direction: Key): Boolean = Window.current.focus.move(direction)
  /** Tab in the window acting. */
  def next(): Boolean = Window.current.focus.next()
  /** Shift+Tab in the window acting. */
  def previous(): Boolean = Window.current.focus.previous()
  /** What no arrow reaches under `root`, in its window (`WindowFocus.unreached`). */
  def unreached(root: Component): List[String] = root.window.focus.unreached(root)
  /** Whether `c` is in a window: under the root of one, focusable or not. */
  def showing(c: Component): Boolean = {
    var at = c
    while (at.parent().nonEmpty) at = at.parent().get
    at match {
      case r: everyui.WindowRoot => r.window.isOpen
      case _ => false
    }
  }

  /** Whether neither `c` nor anything it is in is hidden (`visible` false). */
  private[focus] def unhidden(c: Component): Boolean = {
    var at: Option[Component] = Some(c)
    var seen = true
    while (seen && at.nonEmpty) {
      if (hidden(at.get)) seen = false
      at = at.flatMap(_.parent())
    }
    seen
  }

  /** Whether the app hid `c` (`visible` false): not a scroll's part out of its view, which an arrow still reaches. */
  private[focus] def hidden(c: Component): Boolean =
    !c.notHidden && (!c.saidShown || (c.parent().flatMap(_.parent()) match {
      case Some(scroll: ScrollContainer) => !scroll.outOfView(c)
      case _ => true
    }))

  /** Whether `c` is `ancestor` or somewhere under it. */
  def within(c: Component, ancestor: Component): Boolean = {
    var at: Option[Component] = Some(c)
    var found = false
    while (!found && at.nonEmpty) {
      if (at.exists(_ eq ancestor)) found = true
      at = at.flatMap(_.parent())
    }
    found
  }

  /** Where an arrow may have no stated way between parts of `root`: each container without a layout that holds more
    * than one part taking the focus and states no exit of its own, described. A tool for finding the hand-offs a screen
    * has not stated (the app run with `focusAudit`), not something the app acts on. */
  def unstated(root: Component): List[String] = {
    var found: List[String] = Nil
    var pending: List[Component] = List(root)
    while (pending.nonEmpty) {
      val c = pending.head
      pending = c.childComponents.toList ++ pending.tail
      c match {
        case box: Container if box.laidBy.isEmpty =>
          val parts = box.children().filter(child => hasCandidate(child))
          def states(c: Component): Boolean = c match {
            case b: Container => List(Key.ArrowUp, Key.ArrowDown, Key.ArrowLeft, Key.ArrowRight)
              .exists(d => b.focusExit(d).nonEmpty || b.focusAction(d).nonEmpty) || b.travelsOwnWay
            case _ => false
          }
          // each part by what takes the focus in it first, and whether it says where its arrows go
          def said(part: Component): String =
            candidates(part).headOption.map(_.kind).getOrElse(part.kind) + (if (states(part)) " (states exits)" else "")
          if (parts.length > 1 && !states(box))
            found = found :+ (box.kind + " holds " + parts.map(said).mkString(" | "))
        case _ => ()
      }
    }
    found
  }

  // a component as a person would point at it: the first words or icon shown in it, else the nearest ones around it
  private[everyui] def named(c: Component): String = {
    val own = shownIn(c)
    if (own.nonEmpty) c.kind + " " + own
    else {
      var near = ""
      var at = c.parent()
      while (near.isEmpty && at.nonEmpty) {
        near = shownIn(at.get)
        at = at.get.parent()
      }
      c.kind + (if (near.isEmpty) "" else " near " + near)
    }
  }

  private def shownIn(c: Component): String = {
    var found = ""
    var pending: List[Component] = List(c)
    while (found.isEmpty && pending.nonEmpty) {
      val at = pending.head
      pending = at.childComponents.toList ++ pending.tail
      val k = at.kind
      if (k.startsWith("TextView(") && k.length > 11) found = "\"" + k.substring(9, k.length - 1).take(40) + "\""
      else if (k.startsWith("MaterialIconView(")) found = "[" + k.substring(17, k.length - 1) + "]"
    }
    found
  }


  /** The focusable components under `root`, in tree order. Walked with a stack of its own rather than by recursion: a
    * Roku's stack is small, and every level of a deep tree (a dialog on its sheet) costs it several frames. The stack
    * and what is found are arrays grown as they fill: a list or a vector added to a part at a time is a copy of it per
    * part on a Roku, and a Home of rails is thousands of parts. */
  def candidates(root: Component): Vector[Component] = {
    // (what is still being made in it, a very long message's last paragraphs, made first: their links are stops too)
    everyui.component.Gradual.finishIn(root)
    var stack = new Array[Component](64)
    var depth = 0
    var found = new Array[Component](16)
    var count = 0
    var first = false
    stack(0) = root
    depth = 1
    while (depth > 0) {
      depth -= 1
      val c = stack(depth)
      // nothing hidden, nor anything in it: it cannot be seen to have the focus
      val open = !hidden(c) && !c.takenApart
      if (open && c.focusable()) {
        if (count == found.length) found = grown(found, count)
        found(count) = c
        count += 1
        if (c.tabFirst) first = true
      }
      val kids = c.childComponents
      var i = if (open) kids.length - 1 else -1
      while (i >= 0) {
        if (depth == stack.length) stack = grown(stack, depth)
        stack(depth) = kids(i)
        depth += 1
        i -= 1
      }
    }
    val all = found.take(count).toVector
    // what is marked to come first (a skip link, drawn last to be over the screen) before the rest
    if (first) all.filter(_.tabFirst) ++ all.filterNot(_.tabFirst) else all
  }

  /** Whether anything under `root` (or `root` itself) takes the focus: found at the first that does. */
  def hasCandidate(root: Component): Boolean = {
    var stack = new Array[Component](64)
    stack(0) = root
    var depth = 1
    var found = false
    while (depth > 0 && !found) {
      depth -= 1
      val c = stack(depth)
      if (hidden(c) || c.takenApart) ()
      else if (c.focusable()) found = true
      else {
        val kids = c.childComponents
        var i = kids.length - 1
        while (i >= 0) {
          if (depth == stack.length) stack = grown(stack, depth)
          stack(depth) = kids(i)
          depth += 1
          i -= 1
        }
      }
    }
    found
  }

  /** `items`, `count` of them kept, in an array twice as long. */
  private def grown(items: Array[Component], count: Int): Array[Component] = {
    val bigger = new Array[Component](items.length * 2)
    var i = 0
    while (i < count) {
      bigger(i) = items(i)
      i += 1
    }
    bigger
  }

  private[focus] def centerX(c: Component): Double = c.absoluteLeft + c.size.center()
  private[focus] def centerY(c: Component): Double = c.absoluteTop + c.size.middle()
}
