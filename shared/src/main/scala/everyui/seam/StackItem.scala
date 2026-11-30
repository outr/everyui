package everyui.seam

import everyui.component.Component

/** One of a Stack's places: `id` to find it by, and what it shows for `C`, if anything. `focusable` says whether the
  * focus stops on what it shows as it moves through the stack in order. */
final case class StackItem[C](id: String, view: C => Option[Component], focusable: Boolean = true)
