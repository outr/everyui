package everyui.component.types

/** What a box that scrolls its own words (a [[everyui.text.TextArea]]) does with a scroll over it that its words cannot
  * take: the wheel, a touchpad, a finger's drag, the page keys. `Chain`, the default, as a browser's
  * `overscroll-behavior: auto`: the box scrolls its words first, and only once they are at their end does the scroll go
  * on to the page it is in. `Contain`, as `overscroll-behavior: contain`: a scroll the way its words overflow is the
  * box's, even at their end, and the page moves only by a scroll elsewhere. Either way a scroll a way its words do not
  * overflow (all of them showing, or code's lines wider than the box under a turn down) goes straight to the page. */
enum ScrollChain {
  case Chain, Contain
}
