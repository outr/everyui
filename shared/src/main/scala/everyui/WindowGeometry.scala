package everyui

/** Where a desktop window is and how large, in logical pixels (the desktop's own, before the screen's scale): its
  * frame's corner on the virtual desktop (`x`, `y`), its content's size, whether it is maximised, and the screen it is on
  * by a name that stays the same while the screen is there (Qt's connector name, `DP-1`; JavaFX's bounds, `1920x1080+0+0`).
  * `Window.geometry` follows it; `Platform.openWindow(path, Some(geometry))` opens a window there (a session brought
  * back). Under Wayland a window cannot know or choose its place: `x` and `y` read 0, and only the size and being
  * maximised are restored. */
final case class WindowGeometry(x: Int, y: Int, width: Int, height: Int, maximized: Boolean, screen: String)
