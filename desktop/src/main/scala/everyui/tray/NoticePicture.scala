package everyui.tray

/** What a notification server is given to show of a notice's picture (`DesktopNotices`): a file's address it reads,
  * an icon of the desktop's theme by its name, and, for the portal, the picture's bytes. */
final case class NoticePicture(file: Option[String], themed: Option[String], bytes: Option[Array[Byte]])
