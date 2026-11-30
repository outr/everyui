package everyui.seam

import everyui.component.Component

/** One place for the app's own content: what goes there for `C` (an item, or the component itself), EveryUI's default
  * (often nothing) until the app fills it. Empty, loading and error states are slots with defaults (`emptyView`,
  * `loadingView`, `errorView`); so are a bar's ends (`lead`, `trailing`) and the line under an item (`below`). As a
  * Policy, an instance's follows the app's until it is set.
  *
  * {{{
  *   VirtualList.defaults.emptyView @= (_ => Some(NothingHere()))     // every list
  *   list.emptyView @= (_ => Some(new TextView("No mail")))            // this one
  * }}} */
final class Slot[C](default: => (C => Option[Component])) extends Policy[C => Option[Component]](default) {
  /** What goes in the place for `c`, if anything. */
  def view(c: C): Option[Component] = {
    val f = get
    f(c)
  }
}

object Slot {
  /** A place that holds nothing until the app fills it. */
  def empty[C]: Slot[C] = new Slot[C](_ => None)

  /** An instance's place, following the app's `default` until it is set. */
  def follow[C](default: Slot[C]): Slot[C] = new Slot[C](default())
}
