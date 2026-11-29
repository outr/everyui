package everyui.window

/** What a launch of the app does where it is running already (`Desktop.launch`, `QtDesktop.launch`): a launch from the
  * menu or the taskbar, with no `--path=` and no `--new-window`. A launch at a path, or one `openWindow` makes, is always
  * a window of its own. */
enum Relaunch {
  /** The running app (its primary) opens a new window, and this launch ends: one tray icon, as many windows as wanted. */
  case NewWindow
  /** The running app's first window is brought forward (shown, where the app runs in the tray alone), and this launch
    * ends: an app of one window. */
  case Raise
  /** This launch goes on as a window of its own beside the others. The first of them is still the primary. */
  case Separate
  /** No primary: every launch is an app by itself, each with its own tray icon, as before the desktop had windows. A
    * launch with `--freeze=`, `--screenshot=` or `--walk=` (a check's) is always one. */
  case Independent
}
