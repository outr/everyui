package everyui.seam

/** Where an Action is offered on its part: always shown (`Inline`, a section's "New conversation"), shown while the
  * pointer or the focus is on the part (`Hover`, a row's star), or in its ⋮ and context menu (`Menu`). Every one is
  * reached by the keys: a shown one by the focus, one in the menu by the menu key. */
enum Placement {
  case Inline, Hover, Menu
}
