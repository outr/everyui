package everyui.seam

/** Where an Action is offered on its part, one rule for every kind of part (a message, a block of Markdown, a
  * composer's "+" menu, a paused queue's line, a queued message's chip): always shown (`Inline`, a section's "New
  * conversation"), shown while the pointer or the focus is on the part (`Hover`, a row's star), or in its ⋮ and context
  * menu (`Menu`). `Default`, what an action is made with unless it says, is where the list it is in puts its actions
  * (`Actions.natural`: beside a message, in a block's corner, in the "+" menu, on the queue's line), and the menu where
  * its provider's id starts "menu." (`Actions.inMenu`). Where a part has no such place it is offered in the nearest it
  * has: a part with no menu (a block of Markdown, a queued message's chip) shows it, a part whose actions are all in a
  * menu (the "+") puts it there, and one that is shown only while the pointer or the focus is on it (a message's
  * buttons) shows an `Inline` one then; nothing is dropped. Every one is reached by the keys: a shown one by the focus,
  * one in the menu by the menu key. */
enum Placement {
  case Inline, Hover, Menu, Default
}
