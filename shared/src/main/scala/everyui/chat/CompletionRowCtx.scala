package everyui.chat

import everyui.component.Component
import reactify.Val

/** One row of a list of completions (a composer's, a field's) as its part (`CompletionPopup.row`) is handed it: the
  * completion, its place in the list, which row is lit (read where it changes), and EveryUI's own row (`own`), which a
  * part of the app's may draw inside its own. */
final class CompletionRowCtx(val completion: Completion, val index: Int, val lit: Val[Int], drawOwn: () => Component) {
  /** EveryUI's own row, made now. */
  def own(): Component = drawOwn()
}
