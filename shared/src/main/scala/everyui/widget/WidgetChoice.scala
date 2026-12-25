package everyui.widget

/** One of the app's choices a widget may draw from (a mail account, a calendar, a persona), offered in its configure
  * screen under its `group` ("Mail accounts", "Google: matt@…"), its `picture` beside its label where it has one
  * (0.1.116). */
case class WidgetChoice(key: String, label: String, group: String = "", picture: Option[WidgetPicture] = None)
