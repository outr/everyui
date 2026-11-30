package everyui.focus

/** What the first arrow does in a list a click or a tap put up with its cursor unlit (a menu, a picker: `Lighting`):
  * `Lights` lights the entry the cursor is on, showing where it is before anything moves (a menu's, by default:
  * `Menu.defaults.firstArrow`); `MovesOn` moves on from it, lighting the one it comes to, the cursor's entry counting
  * as current because Enter chooses it lit or not (a quick open's, `FilterPicker.defaults.firstArrow`). Where the cursor
  * is lit already (a key opened it, a remote) every arrow moves. */
enum FirstArrow {
  case Lights, MovesOn
}
