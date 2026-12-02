package everyui.qt

/** An event an app told AT-SPI's readers (a signal on the AT-SPI bus): its interface's last part ("Object", "Focus",
  * "Window"), its member ("StateChanged", "TextCaretMoved", "Announcement", "Focus", "Activate"), the object it is of, its
  * detail ("focused", "insert") and numbers, and what it carries (the words inserted, said). */
case class AtSpiEvent(kind: String, member: String, of: AtSpiNode, detail: String, one: Int, two: Int, carried: Any)
