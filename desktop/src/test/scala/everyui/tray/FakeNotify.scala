package everyui.tray

/** A Notify call a fake notification server heard (`FakeNotifications`): what the app said, and the number it was
  * answered with. */
final case class FakeNotify(id: Int, app: String, replaces: Int, icon: String, summary: String, body: String,
                            actions: Vector[String], hints: Map[String, Any], timeout: Int)
