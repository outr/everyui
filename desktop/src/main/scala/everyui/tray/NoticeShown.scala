package everyui.tray

import everyui.Window
import everyui.push.NoticeAction

/** A notice the desktop's notification server shows (`DesktopNotices`): its tag ("" for none), the window that asked,
  * what a click on it runs there, and its buttons. */
final case class NoticeShown(tag: String, window: Window, onClick: () => Unit, actions: Vector[NoticeAction])
