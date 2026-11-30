package everyui.seam

import everyui.component.Component

/** What a Part's decorator does (`Part.decorate`): handed the part's context and what is drawn for it so far, it gives
  * what is drawn, that wrapped, marked or changed. `id` names it, to replace or take away. */
final case class Decorator[C](id: String, f: (C, Component) => Component)
