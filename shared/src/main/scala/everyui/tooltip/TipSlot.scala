package everyui.tooltip

import everyui.component.{Component, Container}

/** One window's tip (`Window.tips`): what shows there (its component and its plate), its context, what undoes its hooks,
  * and whose is still to come. Each window shows one of its own (`Tooltip`), so a tip in one is never put up in, nor
  * taken down by, another. */
final class TipSlot private[everyui] () {
  private[tooltip] var showing: Option[(Component, Container)] = None
  private[tooltip] var context: Option[TipContext] = None
  private[tooltip] var unhooks: List[() => Unit] = Nil
  private[tooltip] var asked: Int = 0
  private[tooltip] var leaving: Int = 0
  // whose tip is still to come: asked for and not yet shown, none once it shows or is called off
  private[tooltip] var pending: Option[Component] = None
  // the root it was put in
  private[tooltip] var root: everyui.WindowRoot = null
}
