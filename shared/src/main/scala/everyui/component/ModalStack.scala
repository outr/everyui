package everyui.component

import everyui.Window
import everyui.focus.Focus
import everyui.theme.Theme
import reactify.*

/** One window's dialogs (`Window.modals`), as `Modal` describes them: each window keeps its own stack, so a dialog up
  * in one dims, holds the focus and takes Back in that one alone, and the others go on as they were. */
final class ModalStack private[everyui] (owner: Window) {
  private def screenRoot: everyui.WindowRoot = owner.root
  private def held: everyui.focus.WindowFocus = owner.focus
  /** The dialogs up, the top one first. */
  private var layers: List[ModalLayer] = Nil
  private var puts: Int = 0
  /** Where the focus was kept as the first dialog went up (a drawer of the app's own holding it): where it is kept
    * again once the last has closed, rather than nowhere. */
  private var beneath: Option[Component] = None

  /** Where the focus is kept now the stack has changed: the top dialog, else what kept it before the first. */
  private def ruling(): Option[Component] = {
    val now = layers.headOption.map(_.sheet).orElse(beneath.filter(Focus.showing))
    if (layers.isEmpty) beneath = None
    now
  }

  /** How many dialogs have been put up so far: a right click that put one up (a `Menu`) was answered by the app. */
  def opened: Int = puts

  /** Whether something covering the WHOLE screen on its own account is over the top of it — a screensaver.
    *
    * A dialog is drawn over everything, which is right for a dialog and wrong against a screensaver: the screensaver
    * is a screen like any other and so goes UNDER it, leaving a question hanging over a picture nobody is there to
    * read, and holding the focus and Back as well — so the press meant to put the screensaver away answered the
    * dialog instead. Covered, the dialogs stay exactly where they are but are not drawn, do not hold the focus and
    * do not take Back. Uncovered, they are there again with the focus where it was, which is what somebody coming
    * back to the television expects to find. */
  val covered: Var[Boolean] = Var(false)

  covered.attach(now => if (layers.nonEmpty) {
    layers.foreach(_.sheet.visible @= !now)
    unheard()
    layered()
    edged()
    if (now) {
      held.scope @= None
      held.focused @= None
    }
    else {
      held.scope @= layers.headOption.map(_.sheet)
      layers.headOption.foreach(_.inside.focus())
    }
  })

  /** Whether a dialog is up at all, covered or not. */
  def showing: Boolean = {
    forget()
    layers.nonEmpty
  }

  /** The panel of the dialog on top, if one is up. */
  def top: Option[Container] = {
    forget()
    layers.headOption.map(_.panel)
  }

  /** Whether a dialog is up where it can be seen, and so holds the focus and Back: one waiting under a cover does
    * neither, and the screen it waits over answers Back as though it were not there. */
  def inView: Boolean = showing && !covered()

  /** Whether `c` is in a dialog waiting under a cover: not to be focused. A focus put there was on something nobody
    * could see, and OK pressed at the screensaver answered the question hidden under it. */
  def hides(c: Component): Boolean = covered() && layers.exists(layer => Focus.within(c, layer.sheet))

  /** Let go of each dialog whose sheet something else took off the screen (a screen shown in its place, which puts
    * nothing but itself in the host): left on the stack, it went on claiming Back, and keeping the screen under it from
    * hearing it, with nothing on the screen to close. It is gone as though closed, without giving the focus back to
    * what it covered, which has gone with it. */
  private def forget(): Unit = layers.filterNot(layer => Focus.showing(layer.sheet)).foreach { layer =>
    layers = layers.filterNot(_ eq layer)
    layer.release()
    layered()
    unheard()
    edged()
    if (held.scope().exists(_ eq layer.sheet)) held.scope @= (if (covered()) None else ruling())
    let(layer)
    layer.after()
  }

  /** Put `panel` up in place of the dialog on top, if there is one, with the focus on `focus`; `after` hears it close,
    * however it closes, once the focus is back. It is taken apart once it has closed, unless it is put up to `keep`. */
  def show(panel: Container, focus: Component, after: () => Unit = () => (), dismissible: Boolean = true,
           dim: Boolean = true, centre: Boolean = true, keep: Boolean = false): Unit = {
    close()
    over(panel, focus, after, dismissible, dim, centre, keep)
  }

  /** Put `panel` up on top of whatever dialog is up, which is there again when it closes. A sheet that does not `dim`
    * leaves what it covers as it was (a menu over a page), and one that does not `centre` leaves the panel where the
    * caller puts it. One put up to `keep` is left whole once it closes, to be put up again; any other is taken
    * apart. */
  def over(panel: Container, focus: Component, after: () => Unit = () => (), dismissible: Boolean = true,
           dim: Boolean = true, centre: Boolean = true, keep: Boolean = false): Unit = {
    if (layers.isEmpty) beneath = held.scope()
    panel.node.setModal(true)
    val sheet = new Container {
      // over the screen on purpose (`Overlaps`)
      overlays = true
      size.width := screenRoot.size.width
      size.height := screenRoot.size.height
      if (dim) backgroundColor := Theme.backdrop()
      if (centre) {
        panel.position.center := size.center
        panel.position.middle := size.middle
      }
      children += panel
    }
    // put up from the one on top, where that one is in view: its own, and closed with it
    val from = layers.headOption.filter(l => !covered() && Focus.showing(l.sheet))
    val layer = new ModalLayer(sheet, panel, held.before, after, focus, dismissible, centre, keep, from)
    puts += 1
    sheet.event.click.attach(_ => if (layer.dismissible && layers.headOption.exists(_ eq layer)) take(layer))
    panel.event.click.attach(_.consume())
    // Back is this dialog's while it is on top and in view: it closes it, or — where it cannot be dismissed — does
    // nothing at all, rather than reaching whatever is under it
    layer.release = held.onBackEvent(_ =>
      if (!Focus.showing(sheet)) {
        forget()
        false
      }
      else if (covered() || !layers.headOption.exists(_ eq layer)) false
      else {
        if (layer.dismissible) take(layer)
        true
      })
    // on the screen before it is on the stack, which lets go of any dialog whose sheet is not
    screenRoot.children += sheet
    layers = layer :: layers
    unheard()
    layered()
    // the window's edges outside the app's screen (a phone's bars) covered as it is, its colour followed
    sheet.backgroundColor.attach(_ => edged())
    edged()
    // Put up under a cover, it waits there rather than appearing over it: a dialog raised while the screensaver is
    // running is one the viewer is not present for, and it belongs to the screen they left, not to the picture.
    if (covered()) sheet.visible @= false
    else {
      held.scope @= Some(sheet)
      focus.focus()
    }
  }

  /** Take down the dialog on top: the one a button in it closes. */
  def close(): Unit = layers.headOption.foreach(take)

  /** Take down the dialog that is `panel`, wherever it is in the stack — what put up a dialog that cannot be
    * dismissed takes it down this way — and, first, those put up from it (a picker or a confirmation it opened), each
    * hearing it close as it would have; whatever was put up over it from elsewhere (one under a cover) stays. */
  def remove(panel: Container): Unit = layers.find(_.panel eq panel).foreach(take)

  /** Where the focus goes back to when the dialog that is `panel` closes, in place of what had it as it was put up. */
  def returnTo(panel: Container, to: Option[Component]): Unit = layers.find(_.panel eq panel).foreach(_.before = to)

  /** The shortcuts of the dialog that is `panel`, while it is up (`Modal.keymap`): over the window's screen's and the
    * global ones while it is the dialog on top and not covered, made the first time they are asked for. */
  def keymap(panel: Container): Option[everyui.keymap.Keymap] = layers.find(_.panel eq panel).map { layer =>
    val made = layer.keymap
    layered()
    made
  }

  // the keymap of the dialog on top in force in this window (`Keymap.layers`), and no other dialog's
  private var unlayer: () => Unit = () => ()
  private def layered(): Unit = {
    unlayer()
    unlayer = () => ()
    if (!covered()) layers.headOption.flatMap(_.keymapMade).foreach { k =>
      val in = owner.keymapLayers
      in @= k :: in().filterNot(_ eq k)
      unlayer = () => in @= in().filterNot(_ eq k)
    }
  }

  /** Whether the dialog that is `panel` is up here, anywhere in the stack. */
  private[everyui] def holds(panel: Container): Boolean = layers.exists(_.panel eq panel)

  private def take(layer: ModalLayer): Unit = {
    // those put up from it first, the top one first: nothing of a closed dialog is left over the screen under it
    layers.filter(_.descends(layer)).foreach(take)
    val top = layers.headOption.exists(_ eq layer)
    // the one directly above it, if any, now goes back to where this one would have
    var above: Option[ModalLayer] = None
    var rest = layers
    while (rest.nonEmpty && !(rest.head eq layer)) {
      above = Some(rest.head)
      rest = rest.tail
    }
    above.foreach(_.before = layer.before)
    layers = layers.filterNot(_ eq layer)
    layer.release()
    layered()
    // taken apart a turn from now (`let`), not left: no undisposed warning (Component.warnUndisposed)
    screenRoot.children -= Component.heldAside(layer.sheet)
    unheard()
    edged()
    if (top) {
      held.scope @= (if (covered()) None else ruling())
      // back where it was; or, where that has left the screen meanwhile (a card taken off a row read again under the
      // dialog), on what took its place, rather than on nothing. Not under a cover, whose own screen has the focus
      // (or where the panel says it goes back to: `returnFocus`, the app's for every panel with none of its own)
      if (!covered()) {
        val rule = if (layer.panel.handOffs == null) Container.defaults.returnFocus() else layer.panel.handOffs.back()
        held.restore(if (rule eq everyui.focus.ReturnFocus.before) layer.before else rule.to(layer.before))
      }
    }
    let(layer)
    layer.after()
  }

  // what is kept from whatever reads the screen now, under the top dialog's sheet
  private var silenced: List[Component] = Nil

  /** Whatever reads the screen (a screen reader) kept to the top dialog: all under its sheet, the screen and the
    * dialogs it is over, is `readerHidden`, and nothing is once the last has closed or while a cover is over them.
    * What went up over the sheet since (a toast) is still heard. */
  private def unheard(): Unit = {
    val top = if (covered()) None else layers.headOption.map(_.sheet)
    val under = top.map(s => screenRoot.children().takeWhile(c => !(c eq s)).toList).getOrElse(Nil)
    silenced.filterNot(c => c.takenApart || under.exists(_ eq c)).foreach(_.readerHidden @= false)
    under.foreach(_.readerHidden @= true)
    silenced = under
  }

  // the colour the window's edges were last painted, "" the theme's background
  private var edges = ""

  /** What the window's edges outside the app's screen are painted now (`#rrggbb`), "" the theme's background. */
  private[everyui] def edgesPainted: String = edges

  /** The window outside the screen the app is laid out in (behind a phone's bars, round a camera's cutout) painted as
    * the dialogs' sheets cover the screen: each sheet's colour over the one under it, over the theme's background, so a
    * dimmed screen is dimmed to the window's edge and a picture shown whole (`ImageViewer`) is on black to it; the
    * theme's background again once none is up or a cover is over them (`Platform.setEdges`). */
  private def edged(): Unit = {
    val shown = if (covered()) Nil else layers.reverse
    val now =
      if (shown.isEmpty) ""
      else shown.foldLeft(Theme.background()) { (under, layer) =>
        val c = layer.sheet.backgroundColor()
        under.blend(c.withAlpha(1.0), c.alpha)
      }.toHex
    // (sheets that dim nothing, menus', leave them as they were)
    val painted = if (now == Theme.background().toHex) "" else now
    if (painted != edges) {
      edges = painted
      everyui.render.Platform.setEdges(painted)
    }
  }

  /** A dialog closed, taken apart: its sheet, and its panel unless that is kept or has been put up again meanwhile. On
    * a turn of its own, once what closed it and what heard it close are done with it. */
  private def let(layer: ModalLayer): Unit = {
    // the panel off the sheet now, and no longer placed by it: one put up again goes on a sheet of its own, which
    // taking this one apart must not reach, and one kept would hold this one by where it was and how it was placed
    layer.sheet.children -= Component.heldAside(layer.panel)
    layer.panel.leftParent = None
    if (layer.centred) {
      Component.unbind(layer.panel.position.left)
      Component.unbind(layer.panel.position.top)
    }
    everyui.render.Platform.later(() => {
      val again = layer.keep || layers.exists(_.panel eq layer.panel) || Focus.showing(layer.panel)
      Component.disposeGradually(if (again) List(layer.sheet) else List(layer.sheet, layer.panel),
        () => everyui.render.Platform.collect(), "dialog " + layer.panel.kind)
    })
  }
}
