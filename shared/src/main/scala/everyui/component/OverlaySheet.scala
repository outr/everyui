package everyui.component

import everyui.component.types.Semantics
import everyui.event.PointerDrag
import everyui.i18n.Words
import everyui.theme.Theme
import reactify.*

/** The one sheet everything put up as a `Sheet` is (`OverlayForm`): up from the foot of the screen, in the middle of
  * it, over a dimmed screen that closes it tapped, with a grip at its top dragged down to close it (a Close button to a
  * screen reader), or let go of short of a quarter of it (or 64) to go back up. A menu keeps the grip's room inside
  * itself (`grip`, its words below it); anything else has the grip on a strip of its own colour over its top
  * (`raise`). */
object OverlaySheet {
  /** How tall the grip is. */
  val grip: Double = 28.0
  /** The widest a sheet is drawn (on a tablet), in the middle of the foot of the screen: a menu's, a picker's and a
    * dialog's (`Menu.sheetWidest` is this same `Var`). Narrower screens have it as wide as they are. */
  val widest: Var[Double] = Var(640.0)

  /** `panel`, up on a sheet of `Modal`'s, placed at the foot of the screen in the middle, drawn down by `pulled`, and
    * the screen over it dimmed. */
  def place(panel: Container, pulled: Val[Double]): Unit = {
    panel.position.left := (panel.window.root.size.width() - panel.size.width()) / 2.0
    panel.position.top := panel.window.root.size.height() - panel.size.height() + pulled()
    // the dialog's sheet under it, which closes it tapped, dimmed
    panel.parent().foreach(_.backgroundColor := Theme.backdrop())
  }

  /** The grip for `panel`, as wide as it, `grip` tall: tapped (or activated by a screen reader) it closes `panel`, and
    * dragged down it draws `pulled` down, closing `panel` once it is let go further than a quarter of it (or 64). */
  def handle(panel: Container, pulled: Var[Double]): Container = {
    // the bar's width (`Theme.density`), read as it is made
    val barWide = Theme.density().of(36.0)
    val bar = new Container
    bar.size.width @= barWide
    bar.size.height @= 4.0
    bar.radius @= Theme.shape().of(2.0)
    bar.backgroundColor := Theme.muted()
    val handle = new Container
    handle.size.width := panel.size.width()
    handle.size.height @= Theme.density().of(grip)
    handle.semantics @= Semantics.button(Words.close)
    handle.children += bar
    bar.position.left := (handle.size.width() - barWide) / 2.0
    bar.position.top @= Theme.density().of(10.0)
    handle.event.click.attach(_ => Modal.remove(panel))
    val from: Var[Option[Double]] = handle.own(Var(None))
    new PointerDrag(handle, (_, y) => {
      val now = y + handle.absoluteTop
      if (from().isEmpty) from @= Some(now)
      pulled @= math.max(0.0, now - from().getOrElse(now))
    }, () => {
      from @= None
      if (pulled() >= math.max(64.0, panel.size.height() / 4.0)) Modal.remove(panel)
      else pulled @= 0.0
    })
    handle
  }

  /** `panel`, already up on a sheet of `Modal`'s (`Modal.over`, not centred), raised as a sheet: placed at the foot of
    * the screen with the grip on a strip of its own colour over its top, the two drawn down together. */
  def raise(panel: Container): Unit = {
    val pulled: Var[Double] = panel.own(Var(0.0))
    place(panel, pulled)
    val strip = handle(panel, pulled)
    strip.backgroundColor := panel.backgroundColor()
    strip.radius := panel.radius()
    strip.position.left := panel.position.left()
    strip.position.top := panel.position.top() - grip + panel.radius()
    // under the panel, which covers the strip's lower corners
    panel.parent().flatMap(_.asContainer).foreach(sheet => sheet.children @= strip +: sheet.children())
  }

  /** `panel`, already up on a sheet of `Modal`'s (not centred), covering the screen: at its head, in the middle, over a
    * sheet of the screen's own ground. */
  def cover(panel: Container): Unit = {
    panel.position.left := math.max(0.0, (panel.window.root.size.width() - panel.size.width()) / 2.0)
    panel.position.top @= 0.0
    panel.parent().foreach(_.backgroundColor := Theme.background())
  }
}
