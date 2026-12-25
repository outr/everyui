package everyui.launcher

import everyui.widget.WidgetPicture

/** A shortcut the app offers from its icon on the home screen (`LauncherShortcuts`): its `id`, the app's own; its
  * `label`, a word or two, and a `longLabel` a launcher shows where it has the room; its `picture`, the app's icon
  * where it cannot be drawn; and the `path` a press opens the app at (a deep link, as a widget's tap is). */
case class LauncherShortcut(id: String, label: String, longLabel: Option[String] = None, picture: WidgetPicture,
                            path: String)
