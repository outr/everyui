package everyui.component

/** How something put up over the screen is put up (a menu, a picker, a date's calendar, a dialog: their
  * `presentation`): `Drop`ped from what opened it (under a button, at the pointer, under a field), a `Sheet` up from
  * the foot of the screen with a grip to drag it down by, `Centred` (a dialog's middle; a picker a fifth of the way
  * down), or `Full`, covering the screen. A kind with nothing to drop from (a dialog, a picker opened by a shortcut)
  * puts a `Drop` up `Centred`. */
enum OverlayForm {
  case Drop, Sheet, Centred, Full
}
